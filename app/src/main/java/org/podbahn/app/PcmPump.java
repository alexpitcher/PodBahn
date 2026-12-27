package org.podbahn.app;

import java.io.IOException;

/** Copies 16-bit stereo from a capture to a sink, free of Android types. Never reused once stopped. */
final class PcmPump implements PcmRoute.Stream {
    /** Reads and writes are non-blocking: zero means no progress yet, negative means failed. */
    interface Capture {
        void start() throws IOException;
        boolean routed();
        int read(short[] into);
        void release();
    }
    interface Sink {
        void start();
        boolean routed();
        int write(short[] from,int offset,int count);
        void release();
    }
    interface Clock { void sleep(long millis); }

    private static final int IDLE_MS=5;
    private final Capture source;
    private final Sink sink;
    private final Clock clock;
    private final short[] block=new short[2048];
    private volatile boolean stopped;
    private volatile boolean received;
    private volatile long frames;
    private volatile float gain; // Starts silent, even for full-scale USB PCM.

    PcmPump(Capture source,Sink sink,Clock clock) {
        this.source=source; this.sink=sink; this.clock=clock;
    }
    @Override public void setGain(float level) {
        if (!(level>=0 && level<=1)) throw new IllegalArgumentException("gain");
        gain=level;
    }
    private void verify() throws IOException {
        if (!source.routed() || !sink.routed()) throw new IOException("audio route lost");
    }
    @Override public void pump() throws IOException {
        if (stopped) return;
        source.start();
        sink.start();
        while (!stopped) {
            verify();
            int count=source.read(block);
            if (count==0) { clock.sleep(IDLE_MS); continue; }
            if (count<0 || count%2!=0) throw new IOException("capture failed");
            float level=gain;
            for (int i=0;i<count;i++) block[i]=(short)(block[i]*level);
            for (int offset=0;offset<count && !stopped;) {
                verify(); // The route can go between two partial writes.
                if (stopped) return;
                int n=sink.write(block,offset,count-offset);
                if (n==0) { clock.sleep(IDLE_MS); continue; }
                if (n<0) throw new IOException("output failed");
                offset+=n;
                received=true;
                frames+=n/2;
            }
        }
    }
    @Override public void stop() { stopped=true; gain=0; }
    @Override public boolean received() { return received; }
    @Override public long frames() { return frames; }
    @Override public void close() {
        stop();
        source.release();
        sink.release();
    }
}
