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
    /** Bench debug only: buffered, never printed mid-transaction, so logging cannot add
     * latency inside a live timing-sensitive handshake. Print after the session ends. */
    static final List<String> debugLog = new ArrayList<>();
    private static void debug(String s) { if (Boolean.getBoolean("podbahn.authDebug")) debugLog.add(s); }
    /** The device declined one command. The session is still usable. */
    static final class Refused extends IOException {
        Refused(Iap.Rejected cause) { super(cause.getMessage(),cause); }
    }
    enum State { NEW, IDENTIFYING, REMOTE, AUTH_REQUIRED, CLOSED }
    private final Reports io;
    private final HidFraming input, output;
    /** Transaction deadlines only. Replay tests supply virtual time. */
    java.util.function.LongSupplier nanos=System::nanoTime;
    private volatile State state = State.NEW;
    private int version;
    private boolean dirty;
    private int audioRate;
    private int advertised;
    private boolean dualRate, basic, seeking;
    private AccessoryAuth provider;
    private boolean released;
    private int authMessages;
    private boolean authenticated;
    /** Also ask for the Display Remote lingo, which carries the only absolute seek command. */
    synchronized void offerSeeking() {
        if (state!=State.NEW) throw new IllegalStateException("already started");
        seeking=true;
    }
    synchronized boolean seekingOffered() { return seeking && state==State.REMOTE; }
    synchronized boolean authenticated() { return authenticated; }
    synchronized void configure(AccessoryAuth provider, boolean dualRate) {
        if (state!=State.NEW) throw new IllegalStateException("already started");
        this.provider=provider;
        this.dualRate=dualRate;
    }
    synchronized int effectiveRate() {
        // A paused device may resume without repeating attributes. Use only a rate
        // already offered in this session, and only after the caps query.
        return audioRate!=0 ? audioRate : capsSent ? advertised : 0;
    }
    private boolean capsSent;
    synchronized int rate() { return audioRate; }
    private void audio(byte[] p,long end) throws IOException {
        if (advertised==0) throw new IOException("unexpected audio negotiation");
        if (p.length==2 && p[1]==2) {
            // With more than one rate allowed, offer 32, 44.1 and 48 kHz: this iPod answered
            // a two-rate list with "bad parameter".
            send(dualRate ? Iap.frame(10,3,0,0,0x7D,0x00,0,0,0xAC,0x44,0,0,0xBB,0x80)
                          : Iap.frame(10,3,0,0,advertised>>>8,advertised&255),end);
            capsSent=true;
        } else if (p.length>=6 && p[1]==4 && (Iap.number(p,2)==advertised || (dualRate &&
                (Iap.number(p,2)==32000 || Iap.number(p,2)==44100 || Iap.number(p,2)==48000)))) {
            audioRate=(int)Iap.number(p,2);
            send(Iap.frame(10,0,0,4),end);
        } else throw new IOException("unsupported audio event or sample rate: "+Iap.hexDebug(p));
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
        long left = end - nanos.getAsLong();
        if (left <= 0 || Thread.currentThread().isInterrupted())
            throw new java.net.SocketTimeoutException("iAP transaction expired");
        return (int)Math.max(1, TimeUnit.NANOSECONDS.toMillis(left));
    }
    private void send(byte[] frame, long end) throws IOException {
        for (byte[] report : output.encode(frame)) io.write(report, Math.min(8000,remaining(end)));
    }
    private byte[] receive(long end) throws IOException {
        List<byte[]> fragments = new ArrayList<>();
        int total=0;
        for (int n=0; n<4101; n++) {
            byte[] r = io.read(Math.min(8000,remaining(end)));
            if (r == null || r.length < 3 || r.length > 1024) throw new IOException("bad HID length");
            total+=r.length-2;
            if (total>5123) throw new IOException("oversize HID frame");
            fragments.add(r);
            if ((r[1] & 2) == 0) return input.decode(fragments);
        }
        throw new IOException("too many reports");
    }
    int identify() throws IOException { return identify(0); }
    int identify(int rate) throws IOException { return begin(rate,false); }
    int identifyBasic() throws IOException { return begin(0,true); }

    private synchronized int begin(int rate,boolean simple) throws IOException {
        if (rate!=0 && rate!=44100 && rate!=48000) throw new IllegalArgumentException("rate");
        if (state != State.NEW) throw new IOException("already identified");
        state = State.IDENTIFYING;
        try {
            // Certificate transfer and signing take far longer than an ordinary reply.
            long end = nanos.getAsLong() + TimeUnit.SECONDS.toNanos(provider==null?4:60);
            // Legacy Identify has no mandatory ACK. Verify the extended lingo separately.
            advertised=rate;
            basic=simple;
            if (!simple && rate==0 && provider==null && !seeking) send(Iap.mode(true),end);
            else {
                int id=provider==null?0:provider.deviceId();
                int mask=simple?13:seeking?25:17;
                send(Iap.frame(0,19,0,0,rate==0?0:4,mask,0,0,0,provider==null?0:2, // authenticate immediately (2.0)
                    id>>>24,id>>>16&255,id>>>8&255,id&255),end);
                generalAck(19,end);
                if (provider!=null && !authenticated) {
                    collect(end, f -> {
                        byte[] p=Iap.payload(f);
                        // A late success reply to an earlier identification is harmless.
                        if (p.length==4 && p[0]==0 && p[1]==2 && p[2]==0 && p[3]==19) return false;
                        throw new IOException("authentication incomplete, got "+Iap.hexDebug(p));
                    },true);
                }
                if (provider!=null) end = nanos.getAsLong() + TimeUnit.SECONDS.toNanos(4);
                if (!simple) {
                    send(Iap.frame(0,5),end);
                    generalAck(5,end);
                }
            }
            int lingo=simple?2:4;
            send(Iap.frame(0,15,lingo),end);
            collect(end, frame -> {
                byte[] p = Iap.payload(frame);
                if (p.length == 4 && p[0]==0 && p[1]==2 && p[2]==0 && p[3]==1) return false;
                if (p.length!=5 || p[0]!=0 || p[1]!=16 || p[2]!=lingo || p[3]==0)
                    throw new IOException("no requested lingo version");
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
            if (p.length==8 && p[0]==0 && p[1]==2 && p[2]==6 && p[3]==cmd) return false; // pending
            if (p.length!=4 || p[0]!=0 || p[1]!=2 || p[2]!=0 || p[3]!=cmd)
                throw new IOException("general command refused: "+cmd+", got "+Iap.hexDebug(p));
            return true;
        });
    }
    private boolean auth(byte[] p,long end) throws IOException {
        if (p.length<2 || p[0]!=0) return false;
        int cmd=Iap.u(p[1]);
        debug("auth frame cmd="+cmd+" "+Iap.hexDebug(p));
        // GetAccessoryInfo capabilities: answer that only the capability list itself is offered.
        if (cmd==39 && provider!=null && p.length>=3 && p[2]==0) {
            send(Iap.frame(0,40,0,0,0,0,1),end);
            return true;
        }
        // The iPod acknowledges each certificate section except the last.
        boolean nextSection = cmd==2 && p.length==4 && p[3]==21 && provider!=null && !authenticated;
        if (cmd!=20 && cmd!=22 && cmd!=23 && cmd!=25 && !nextSection) return false;
        if (nextSection && p[2]!=0) { debug("nextSection reject: "+Iap.hexDebug(p)); throw new IOException("authentication rejected"); }
        if (provider==null) {
            state=State.AUTH_REQUIRED;
            throw new IOException("accessory authentication requested");
        }
        if (authenticated || ++authMessages>64) throw new IOException("unexpected authentication traffic");
        if (cmd==22 || cmd==25) {
            if (p.length<3 || p[2]!=0) { debug("cmd"+cmd+" reject: "+Iap.hexDebug(p)); throw new IOException("authentication rejected"); }
            if (cmd==25) {
                if (!signatureSent) throw new IOException("unsolicited authentication status");
                authenticated=true;
            }
        }
        byte[] response=provider.respond(p.clone(),remaining(end));
        if (response!=null) {
            byte[] body=Iap.payload(response);
            int expected=cmd==23?24:21;
            if (cmd==25 || body.length<3 || body[0]!=0 || body[1]!=expected)
                throw new IOException("invalid provider response");
            send(response,end);
            if (cmd==23) signatureSent=true;
        } else if (cmd==20 || cmd==23 || nextSection) throw new IOException("missing provider response");
        return true;
    }
    private boolean signatureSent;
    private void collect(long end, Collector sink) throws IOException { collect(end,sink,false); }
    private void collect(long end, Collector sink,boolean waitingAuth) throws IOException {
        for (int n=0; n<8192; n++) {
            byte[] frame = receive(end);
            byte[] p = Iap.payload(frame);
            if (auth(p,end)) {
                if (waitingAuth && authenticated) return;
                continue;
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
            long end = nanos.getAsLong()+TimeUnit.SECONDS.toNanos(8);
            send(frame,end);
            collect(end,sink);
        } catch (Iap.Rejected no) {
            // Never retried or substituted. The caller decides what a refusal means.
            throw new Refused(no);
        } catch (IOException | RuntimeException ex) { throw fail(ex); }
    }
    enum Key {
        PLAY_PAUSE(1), NEXT(8), PREVIOUS(16);
        final int mask;
        Key(int mask) { this.mask=mask; }
    }
    synchronized void press(Key key) throws IOException {
        if (state!=State.REMOTE || !basic) throw new IOException("simple remote not selected");
        long end=nanos.getAsLong()+TimeUnit.SECONDS.toNanos(2);
        try {
            send(Iap.frame(2,0,key.mask),end);
            send(Iap.frame(2,0,0),end);
        } catch (IOException | RuntimeException e) { throw fail(e); }
    }
    synchronized int powerStatus() throws IOException {
        if (!basic) throw new IOException("display remote not selected");
        int[] status=new int[1];
        request(Iap.frame(3,26),f -> {
            byte[] p=Iap.payload(f);
            if (p.length!=4 || p[0]!=3 || p[1]!=27) throw new IOException("display remote power unavailable");
            status[0]=CarLibrary.word(p,2);
            return true;
        });
        return status[0];
    }
    private byte[] displayExchange(byte[] frame,byte[] q) throws IOException {
        int cmd=Iap.u(q[1]);
        if (!seeking || (cmd!=Iap.GET_STATE_INFO && cmd!=Iap.SET_STATE_INFO))
            throw new IOException("display command not offered");
        byte[][] reply=new byte[1][];
        request(frame, f -> {
            byte[] p=Iap.payload(f);
            // An ACK answers a Set, and refuses a Get.
            if (p.length==4 && p[0]==3 && p[1]==0) {
                if (p[2]==6) return false;
                Iap.displayAcknowledge(f,cmd);
                if (cmd==Iap.GET_STATE_INFO) throw new IOException("state information missing");
            } else if (cmd!=Iap.GET_STATE_INFO || p.length<3 || p[0]!=3 || p[1]!=13 || p[2]!=q[2])
                throw new IOException("unexpected display reply");
            reply[0]=f;
            return true;
        });
        return reply[0];
    }
    public byte[] exchange(byte[] frame) throws IOException {
        byte[] q=Iap.payload(frame);
        if (!basic && q.length>=2 && q[0]==3) return displayExchange(frame,q);
        if (basic || q.length<3 || q[0]!=4 || q[1]!=0) throw new IOException("expected extended command");
        int cmd=Iap.u(q[2]);
        byte[][] reply=new byte[1][];
        request(frame, f -> {
            if (cmd==Iap.CONTROL || cmd==Iap.JUMP || cmd==Iap.PLAY_SELECTION || cmd==22 || cmd==23) Iap.acknowledge(f,cmd);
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
        if (released) return;
        released=true;
        try { io.close(); } finally { if (provider!=null) provider.close(); }
    }
}
