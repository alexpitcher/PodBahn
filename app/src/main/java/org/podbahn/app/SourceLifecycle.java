package org.podbahn.app;

/**
 * Decides what focus changes, media buttons and detach do to one source. Free of Android types.
 *
 * Focus callbacks record the latest state at once and queue a reconcile, so a burst of
 * changes is settled by where focus ended up, not by the order the queue happens to run.
 * One instance serves one device connection; once closed it does nothing, so a late
 * callback cannot reach a newer session.
 */
final class SourceLifecycle {
    enum Focus { GAIN, TRANSIENT_LOSS, LOSS }
    /** Run on the source's worker thread. */
    interface Scheduler {
        void post(Runnable task);
        void postFirst(Runnable task);
    }
    interface Port {
        /** Sends one command (0 reads only), then reads state. Never retries. May close the source. */
        void run(int command);
        /** As of the last successful read. */
        boolean playing();
        /** Stops audio at once. Callable from any thread. */
        void silence();
        /** A stopped stream is never reused; open a new one at the next read. */
        void rebuildRoute();
        boolean closed();
        void close();
    }
    static final int PLAY=10, PAUSE=11;

    private final Scheduler scheduler;
    private final Port port;
    private volatile Focus focus=Focus.GAIN;
    private volatile boolean silenced;
    private boolean interrupted, wasPlaying;
    /** What the person last asked for while focus was away, if anything. */
    private Boolean wish;

    SourceLifecycle(Scheduler scheduler,Port port) { this.scheduler=scheduler; this.port=port; }

    /** May be called from any thread. A permanent loss cannot be undone. */
    void onFocus(Focus change) {
        if (focus==Focus.LOSS) return;
        focus=change;
        if (change==Focus.GAIN) { scheduler.post(this::reconcile); return; }
        // Silence immediately even if the worker is waiting for a USB reply.
        silenced=true;
        port.silence();
        scheduler.postFirst(this::reconcile);
    }
    /** Whether an audio route may be open. */
    boolean audible() { return focus==Focus.GAIN && !interrupted; }

    private void reconcile() {
        if (port.closed()) return;
        // A stream opened while the loss was arriving missed the first silence.
        if (focus!=Focus.GAIN) port.silence();
        if (focus==Focus.LOSS) {
            port.run(PAUSE);
            port.close();
        } else if (focus==Focus.TRANSIENT_LOSS) {
            if (interrupted) return;
            interrupted=true; // First, so this read cannot reopen the audio route.
            port.run(0);
            wasPlaying=port.playing();
            if (wasPlaying && !port.closed()) port.run(PAUSE);
        } else if (interrupted || silenced || wish!=null) {
            boolean resume=wish!=null ? wish : interrupted && wasPlaying;
            boolean pause=wish!=null && !wish;
            interrupted=false;
            wish=null;
            if (silenced) {
                silenced=false;
                port.rebuildRoute();
            }
            port.run(resume ? PLAY : pause ? PAUSE : 0);
        }
    }
    // While focus is away, only remember what to do when it returns.
    // A command sent now is newer than anything remembered, even if regain has not been reconciled yet.
    void onPlay() { if (audible()) { wish=null; port.run(PLAY); } else wish=true; }
    void onPause() { if (audible()) { wish=null; port.run(PAUSE); } else wish=false; }
    /** Sent once, when asked. Never queued or repeated. */
    void onSkip(int command) { if (!port.closed()) port.run(command); }
    void onStop() {
        if (port.closed()) return;
        port.run(PAUSE);
        port.close();
    }
    void onDetach() { if (!port.closed()) port.close(); }
}
