package org.podbahn.app;

import java.io.IOException;
import java.util.function.Consumer;

/** At most one audio stream, replaced when the negotiated rate changes. Apply from one thread. */
final class PcmRoute {
    interface Stream extends AutoCloseable {
        void setGain(float level);
        void pump() throws IOException;
        void stop();
        boolean received();
        /** Sample frames written to the sink so far. */
        default long frames() { return received() ? 1 : 0; }
        @Override void close();
    }
    interface Factory { Stream open(int rate) throws IOException; }

    private final Factory factory;
    private final Consumer<Exception> failed;
    private final long stopMillis;
    private volatile Stream current;
    private Thread thread;
    private int rate;

    PcmRoute(Factory factory,Consumer<Exception> failed,long stopMillis) {
        this.factory=factory; this.failed=failed; this.stopMillis=stopMillis;
    }
    /** Zero means no rate is known yet, which changes nothing. */
    void apply(int wanted,float gain) throws IOException {
        if (wanted==0 || wanted==rate) return;
        if (wanted!=44100 && wanted!=48000) throw new IOException("unsupported sample rate "+wanted);
        if (current!=null) {
            current.stop();
            try { thread.join(stopMillis); }
            catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IOException("audio restart interrupted",ex);
            }
            if (thread.isAlive()) throw new IOException("previous route still open");
        }
        Stream stream=factory.open(wanted);
        rate=wanted;
        current=stream;
        thread=new Thread(() -> {
            try (Stream owned=stream) {
                owned.setGain(gain);
                owned.pump();
            } catch (RuntimeException | IOException ex) {
                failed.accept(ex);
            }
        },"PodBahn PCM");
        thread.start();
    }
    /** The next apply opens a fresh stream even at the same rate, after joining the old one. */
    void rebuild() { rate=0; }
    boolean active() { return current!=null; }
    /** Silences at once, from any thread. The stream releases itself. */
    void stop() {
        Stream stream=current;
        if (stream!=null) stream.stop();
    }
    long frames() { Stream stream=current; return stream==null ? 0 : stream.frames(); }
    boolean received() {
        Stream stream=current;
        return stream!=null && stream.received();
    }
}
