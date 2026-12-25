package org.podbahn.app;

import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Single owner of a legacy, non-transaction-ID session. Fail closed on lost framing. */
final class CarLink implements PlayerSession.Transport, Closeable {
    interface Reports extends Closeable {
        void write(byte[] report, int timeoutMs) throws IOException;
        byte[] read(int timeoutMs) throws IOException;
    }
    interface Collector { boolean accept(byte[] frame) throws IOException; }
    enum State { NEW, IDENTIFYING, REMOTE, AUTH_REQUIRED, CLOSED }
    private final Reports io;
    private final HidFraming input, output;
    private volatile State state = State.NEW;
    private int version;
    private boolean dirty;
    private int audioRate;
    private int advertised;
    synchronized int rate() { return audioRate; }
    private void audio(byte[] p,long end) throws IOException {
        if (advertised==0) throw new IOException("unexpected audio negotiation");
        if (p.length==2 && p[1]==2) {
            send(Iap.frame(10,3,0,0,advertised>>>8,advertised&255),end);
        } else if (p.length>=6 && p[1]==4 && Iap.number(p,2)==advertised) {
            audioRate=advertised;
            send(Iap.frame(10,0,0,4),end);
        } else throw new IOException("unsupported audio event or sample rate");
    }

    CarLink(Reports io, HidFraming input, HidFraming output) {
        this.io = io;
        this.input = input;
        this.output = output;
    }
    State state() { return state; }
    synchronized boolean takeChange() {
        boolean changed = dirty;
        dirty = false;
        return changed;
    }
    private int remaining(long end) throws IOException {
        long left = end - System.nanoTime();
        if (left <= 0 || Thread.currentThread().isInterrupted())
            throw new java.net.SocketTimeoutException("iAP transaction expired");
        return (int)Math.max(1, TimeUnit.NANOSECONDS.toMillis(left));
    }
    private void send(byte[] frame, long end) throws IOException {
        for (byte[] report : output.encode(frame)) io.write(report, remaining(end));
    }
    private byte[] receive(long end) throws IOException {
        List<byte[]> fragments = new ArrayList<>();
        int total=0;
        for (int n=0; n<4101; n++) {
            byte[] r = io.read(remaining(end));
            if (r == null || r.length < 3 || r.length > 1024) throw new IOException("bad HID length");
            total+=r.length-2;
            if (total>5123) throw new IOException("oversize HID frame");
            fragments.add(r);
            if ((r[1] & 2) == 0) return input.decode(fragments);
        }
        throw new IOException("too many reports");
    }
    int identify() throws IOException { return identify(0); }
    synchronized int identify(int rate) throws IOException {
        if (rate!=0 && rate!=44100 && rate!=48000) throw new IllegalArgumentException("rate");
        if (state != State.NEW) throw new IOException("already identified");
        state = State.IDENTIFYING;
        try {
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
            // Legacy Identify has no mandatory ACK. Verify the extended lingo separately.
            advertised=rate;
            if (rate==0) send(Iap.mode(true),end);
            else {
                // General, extended interface and digital audio. No certificate or device identity.
                send(Iap.frame(0,19,0,0,4,17,0,0,0,0,0,0,0,0),end);
                generalAck(19,end);
                send(Iap.frame(0,5),end);
                generalAck(5,end);
            }
            send(Iap.frame(0,15,4),end);
            collect(end, frame -> {
                byte[] p = Iap.payload(frame);
                if (p.length == 4 && p[0]==0 && p[1]==2 && p[2]==0 && p[3]==1) return false;
                if (p.length!=5 || p[0]!=0 || p[1]!=16 || p[2]!=4 || p[3]==0)
                    throw new IOException("no extended interface version");
                version = Iap.u(p[3])*256 + Iap.u(p[4]);
                return true;
            });
            state = State.REMOTE;
            return version;
        } catch (IOException | RuntimeException ex) { throw fail(ex); }
    }
    private void generalAck(int cmd,long end) throws IOException {
        collect(end, frame -> {
            byte[] p=Iap.payload(frame);
            if (p.length!=4 || p[0]!=0 || p[1]!=2 || p[2]!=0 || p[3]!=cmd)
                throw new IOException("general command refused: "+cmd);
            return true;
        });
    }
    private void collect(long end, Collector sink) throws IOException {
        for (int n=0; n<8192; n++) {
            byte[] frame = receive(end);
            byte[] p = Iap.payload(frame);
            if (p.length>=2 && p[0]==0 && (p[1]==20 || p[1]==23)) {
                state = State.AUTH_REQUIRED;
                throw new IOException("accessory authentication requested");
            }
            if (p[0]==10) { audio(p,end); continue; }
            if (p.length>=4 && p[0]==4 && p[1]==0 && p[2]==39) {
                dirty = true;
                continue;
            }
            if (sink.accept(frame)) return;
        }
        throw new IOException("response limit");
    }
    synchronized void request(byte[] frame, Collector sink) throws IOException {
        if (state!=State.REMOTE) throw new IOException("no remote session");
        try {
            long end = System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
            send(frame,end);
            collect(end,sink);
        } catch (IOException | RuntimeException ex) { throw fail(ex); }
    }
    public byte[] exchange(byte[] frame) throws IOException {
        byte[] q=Iap.payload(frame);
        if (q.length<3 || q[0]!=4 || q[1]!=0) throw new IOException("expected extended command");
        int cmd=Iap.u(q[2]);
        byte[][] reply=new byte[1][];
        request(frame, f -> {
            if (cmd==Iap.CONTROL || cmd==Iap.JUMP || cmd==22 || cmd==23) Iap.acknowledge(f,cmd);
            else Iap.response(f,cmd,0);
            reply[0]=f;
            return true;
        });
        return reply[0];
    }
    private IOException fail(Exception error) {
        try { close(); } catch (IOException cleanup) { error.addSuppressed(cleanup); }
        return new IOException("iAP session ended: "+error.getMessage(),error);
    }
    public synchronized void close() throws IOException {
        if (state!=State.AUTH_REQUIRED) state=State.CLOSED;
        io.close();
    }
}
