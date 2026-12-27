package org.podbahn.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;

/**
 * Carries CarLink over the dock connector's serial pins (19200 8N1) in place of USB HID.
 * CarLink speaks in reports, so this joins the reports it writes back into one serial frame and
 * wraps each frame that arrives. Use {@link #framing()} for both directions of the CarLink.
 * Not yet tried against a physical iPod.
 */
final class SerialReports implements CarLink.Reports {
    /** The UART, supplied by the platform. read returns 0 if nothing arrived in time. */
    interface Uart extends AutoCloseable {
        void write(byte[] data,int timeoutMs) throws IOException;
        int read(byte[] into,int timeoutMs) throws IOException;
        @Override void close() throws IOException;
    }
    private static final HidFraming FRAMING=new HidFraming(new HidFraming.Definition(1,1024));
    static HidFraming framing() { return FRAMING; }

    private final Uart uart;
    private final ByteArrayOutputStream out=new ByteArrayOutputStream();
    private final ArrayDeque<byte[]> ready=new ArrayDeque<>();
    private byte[] in=new byte[0];

    SerialReports(Uart uart) { this.uart=uart; }

    @Override public void write(byte[] report,int timeoutMs) throws IOException {
        if ((report[1]&1)==0) { out.reset(); out.write(0xff); } // HID reports omit the serial sync byte
        out.write(report,2,report.length-2);
        if ((report[1]&2)!=0) return;
        byte[] data=out.toByteArray();
        out.reset();
        int length=frameLength(data,data.length);
        if (length<=0 || length>data.length) throw new IOException("incomplete frame");
        uart.write(Arrays.copyOf(data,length),timeoutMs); // without the report padding
    }

    @Override public byte[] read(int timeoutMs) throws IOException {
        long end=System.nanoTime()+timeoutMs*1_000_000L;
        byte[] chunk=new byte[512];
        while (ready.isEmpty()) {
            byte[] frame=next();
            if (frame!=null) {
                List<byte[]> reports=FRAMING.encode(frame);
                ready.addAll(reports);
                break;
            }
            long left=(end-System.nanoTime())/1_000_000L;
            if (left<=0) throw new IOException("serial read timed out");
            int n=uart.read(chunk,(int)left);
            if (n>0) {
                int old=in.length;
                in=Arrays.copyOf(in,old+n);
                System.arraycopy(chunk,0,in,old,n);
            }
        }
        return ready.remove();
    }

    /** The next complete frame with a good checksum, discarding line noise; null if none yet. */
    private byte[] next() {
        while (in.length>0) {
            if ((in[0]&255)!=255 || (in.length>1 && in[1]!=0x55)) { drop(1); continue; }
            int length=frameLength(in,in.length);
            if (length<0) { drop(1); continue; }
            if (length==0 || length>in.length) return null;
            int sum=0;
            for (int i=2;i<length;i++) sum+=in[i];
            if ((sum&255)!=0) { drop(1); continue; }
            byte[] frame=Arrays.copyOf(in,length);
            drop(length);
            return frame;
        }
        return null;
    }
    private void drop(int n) { in=Arrays.copyOfRange(in,n,in.length); }

    /** Whole frame length, 0 if the header is not all here, -1 if it cannot be one. */
    private static int frameLength(byte[] f,int have) {
        if (have<3) return 0;
        int n=f[2]&255;
        if (n!=0) return n+4;
        if (have<5) return 0;
        n=(f[3]&255)<<8 | (f[4]&255);
        return n<256 || n>4096 ? -1 : n+6;
    }

    @Override public void close() throws IOException { uart.close(); }
}
