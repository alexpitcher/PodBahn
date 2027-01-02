package org.podbahn.app;

import android.content.*;
import android.media.*;
import android.media.session.*;
import android.os.Handler;
import java.io.IOException;
import java.util.List;

/** One explicit source selection per connection. Bind on a dedicated HandlerThread. */
final class CarSource implements AutoCloseable {
    /** All calls arrive on the source worker. */
    interface Listener {
        default void onSnapshot(PlayerSession.Snapshot snapshot) {}
        /** A request the device declined, or that did not take effect. The session continues. */
        default void onNotice(String message) {}
        default void onClosed(SessionHealth.Terminal reason) {}
    }

    private final Handler worker;
    private final AudioManager manager;
    private final AudioFocusRequest focus;
    private final MediaSession media;
    private final CarLink link;
    final CarLibrary library;
    private final PlayerSession player;
    private final SourceLifecycle lifecycle;
    final SessionHealth health;
    private Listener listener=new Listener() {};
    private boolean closed, focused, selected, seekable;
    private volatile Exception failure, audioFailure;
    private PlayerSession.Snapshot latest;
    MediaSession.Token token() { return media.getSessionToken(); }
    Exception failure() { return failure; }
    Exception audioFailure() { return audioFailure; }
    boolean open() { return !closed; }
    boolean seekable() { return seekable; }

    CarSource(Context context, Handler worker, CarLink link) {
        this(context,worker,link,new SessionHealth(android.os.SystemClock::elapsedRealtime));
    }
    CarSource(Context context, Handler worker, CarLink link, SessionHealth health) {
        Context app=context.getApplicationContext();
        this.worker=worker;
        this.link=link;
        this.health=health;
        library=new CarLibrary(link);
        player=new PlayerSession(link);
        audio=new PcmRoute(rate -> factory.open(rate),ex -> {
            // Losing sound must not lose control of the iPod.
            audioFailure=ex;
            health.route("failed: "+ex.getMessage());
        },1200);
        lifecycle=new SourceLifecycle(new SourceLifecycle.Scheduler() {
            @Override public void post(Runnable task) { CarSource.this.worker.post(task); }
            @Override public void postFirst(Runnable task) { CarSource.this.worker.postAtFrontOfQueue(task); }
        },new SourceLifecycle.Port() {
            @Override public void run(int command) { runCommand(command); }
            @Override public boolean playing() { return playing; }
            @Override public void silence() { stopAudio(); }
            @Override public void rebuildRoute() { audio.rebuild(); }
            @Override public boolean closed() { return closed; }
            @Override public void close() { CarSource.this.close(); }
        });
        manager=app.getSystemService(AudioManager.class);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(UsbPcm.attributes())
            .setOnAudioFocusChangeListener(change -> {
                if (change==AudioManager.AUDIOFOCUS_LOSS) health.end(SessionHealth.Terminal.FOCUS_LOST,null);
                lifecycle.onFocus(
                    change==AudioManager.AUDIOFOCUS_GAIN ? SourceLifecycle.Focus.GAIN
                    : change==AudioManager.AUDIOFOCUS_LOSS ? SourceLifecycle.Focus.LOSS
                    : SourceLifecycle.Focus.TRANSIENT_LOSS);
                }, new Handler(android.os.Looper.getMainLooper())).build();
        media=new MediaSession(app,"PodBahn USB");
        media.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { lifecycle.onPlay(); }
            @Override public void onPause() { lifecycle.onPause(); }
            @Override public void onSkipToNext() { lifecycle.onSkip(Iap.NEXT); }
            @Override public void onSkipToPrevious() { lifecycle.onSkip(Iap.PREVIOUS); }
            @Override public void onSeekTo(long position) { seek(position); }
            @Override public void onStop() { stop(); }
        },worker);
    }
    void listen(Listener l) { listener=l; }

    // The on-screen controls and the media session share these. Call on the source worker.
    void play() { lifecycle.onPlay(); }
    void pause() { lifecycle.onPause(); }
    void next() { lifecycle.onSkip(Iap.NEXT); }
    void previous() { lifecycle.onSkip(Iap.PREVIOUS); }
    void stop() {
        health.end(SessionHealth.Terminal.STOPPED,null);
        lifecycle.onStop();
    }
    /** The device is gone. Silences from any thread; call the rest on the worker. */
    void detached() {
        health.end(SessionHealth.Terminal.DETACHED,null);
        stopAudio();
        if (worker.getLooper().isCurrentThread()) lifecycle.onDetach(); else worker.post(lifecycle::onDetach);
    }

    PlayerSession.Snapshot select(int requestedRate) throws IOException {
        if (closed || selected || !worker.getLooper().isCurrentThread())
            throw new IllegalStateException("select once on source worker");
        try {
            selected=true;
            link.identify(requestedRate);
            health.reached("accessory identified");
            PlayerSession.Snapshot initial=refresh();
            health.reached("track metadata read");
            focused=manager.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            if (!focused) throw new IOException("focus denied");
            media.setActive(true);
            worker.postDelayed(poll,POLL_MS);
            return initial;
        } catch (IOException | RuntimeException e) {
            health.end(SessionHealth.Terminal.FAILED,e);
            close();
            throw e;
        }
    }
    /** Seeking is offered only once the device has answered a position query. */
    void probeSeeking() {
        if (closed || !link.seekingOffered()) return;
        try {
            link.exchange(Iap.display(Iap.GET_STATE_INFO,Iap.TRACK_TIME));
            seekable=true;
            health.note("seeking available");
            publishState();
        } catch (CarLink.Refused ex) {
            health.note("seeking not offered by this device");
        } catch (IOException | RuntimeException ex) { fail(ex); }
    }
    /** Sent once, then confirmed against the reported position. */
    void seek(long millis) {
        if (closed || !focused || !seekable || latest==null || latest.durationMs<=0) return;
        long target=Math.max(0,Math.min(millis,latest.durationMs-1000));
        try {
            long index=latest.index;
            player.seek(target);
            PlayerSession.Snapshot after=refresh();
            if (after.index==index && Math.abs(after.elapsedMs-target)>SEEK_SLACK_MS) {
                seekable=false;
                health.note("seek not confirmed");
                publishState();
                listener.onNotice("The iPod did not move to that position, so seeking is off.");
            }
        } catch (CarLink.Refused ex) {
            seekable=false;
            health.note("seek refused");
            publishState();
            listener.onNotice("This iPod does not allow seeking.");
        } catch (PlayerSession.Unsettled ex) {
            health.note("track changed during seek");
        } catch (IOException | RuntimeException ex) { fail(ex); }
    }
    /** Runs a library request between polls. A refusal leaves the session usable. */
    interface Query<T> { T run(CarLibrary library) throws IOException; }
    <T> T browse(Query<T> query) throws IOException {
        if (closed) throw new IOException("disconnected");
        try { return query.run(library); }
        catch (CarLink.Refused ex) { throw ex; }
        catch (IOException | RuntimeException ex) { fail(ex); throw ex; }
    }
    /**
     * Plays one row of a database selection. The selection is made again and the row's name
     * compared first, so a stale screen cannot start something else.
     */
    boolean playSelection(CarLibrary.Category group,int groupIndex,String groupName,int row,String name) {
        if (closed || !focused) return false;
        try {
            library.reset();
            if (group!=null) {
                if (!matches(library.page(group,groupIndex,1),groupName)) return stale();
                library.select(group,groupIndex);
            }
            if (!matches(library.page(CarLibrary.Category.TRACK,row,1),name)) return stale();
            library.play(row);
            PlayerSession.Snapshot s=refresh();
            updateRoute();
            if (!name.equals(s.title)) {
                listener.onNotice("The iPod started a different track.");
                return false;
            }
            // Choosing a song asks for it to play.
            if (!s.playing) lifecycle.onPlay();
            return true;
        } catch (CarLink.Refused ex) {
            listener.onNotice("This iPod did not allow that track to be chosen.");
        } catch (PlayerSession.Unsettled ex) {
            health.note("track changed during selection");
        } catch (IOException | RuntimeException ex) { fail(ex); }
        return false;
    }
    private static boolean matches(List<String> found,String expected) {
        return found.size()==1 && found.get(0).equals(expected);
    }
    private boolean stale() {
        listener.onNotice("The library changed. Open it again.");
        return false;
    }
    /** How many tracks are queued, or 0 if the device will not say. */
    int queueSize() {
        if (closed) return 0;
        try {
            long n=Iap.number(Iap.response(link.exchange(Iap.command(Iap.COUNT)),Iap.COUNT,4),3);
            return n>Integer.MAX_VALUE ? 0 : (int)n;
        } catch (CarLink.Refused ex) {
            health.note("queue size not offered");
        } catch (IOException | RuntimeException ex) { fail(ex); }
        return 0;
    }
    /**
     * Exercises every read endpoint the app uses against the live, authenticated device, logging
     * each call's result or refusal. Never starts, stops or changes what is playing. A genuine
     * link failure (not a refusal) aborts the rest of the sweep and ends the session, same as any
     * other command would.
     */
    void sweep() {
        if (closed) { health.note("sweep: session closed, nothing to test"); return; }
        health.note("sweep: starting full endpoint sweep");
        try {
            library.reset();
            health.note("sweep: reset ok");
            for (CarLibrary.Category c : CarLibrary.Category.values()) {
                try {
                    long n = library.count(c);
                    if (n <= 0) { health.note("sweep: "+c+" count=0"); continue; }
                    List<String> sample = library.page(c, 0, (int) Math.min(5, n));
                    health.note("sweep: "+c+" count="+n+" sample="+sample);
                } catch (CarLink.Refused ex) {
                    health.note("sweep: "+c+" refused");
                }
            }
            try {
                health.note("sweep: artwork formats="+library.formats());
            } catch (CarLink.Refused ex) {
                health.note("sweep: artwork formats refused");
            }
        } catch (IOException | RuntimeException ex) {
            health.note("sweep: aborted: "+ex.getMessage());
            fail(ex);
            return;
        }
        ArtworkImage art = artwork();
        health.note("sweep: current-track artwork "+(art==null ? "unavailable" : art.width+"x"+art.height));
        health.note("sweep: queue size="+queueSize());
        probeSeeking();
        health.note("sweep: seekable="+seekable);
        PlayerSession.Snapshot s=latest;
        health.note("sweep: snapshot "+(s==null ? "none" : "title="+s.title+" artist="+s.artist+
            " album="+s.album+" playing="+s.playing+" elapsed="+s.elapsedMs+" duration="+s.durationMs));
        health.note("sweep: complete");
    }
    /** Artwork for the playing track, or null. Never ends a session for missing art. */
    ArtworkImage artwork() {
        if (closed || latest==null || latest.index==PlayerSession.NO_TRACK || latest.index>Integer.MAX_VALUE) return null;
        try {
            int format=-1;
            for (int id:library.formats()) { format=id; break; }
            if (format<0) return null;
            CarLibrary.Artwork art=library.artwork((int)latest.index,format);
            return art.pixels==null ? null : ArtworkImage.decode(art);
        } catch (CarLink.Refused ex) {
            health.note("artwork not offered");
        } catch (IOException | RuntimeException ex) {
            // A broken frame closes the link; an undecodable image leaves it usable.
            if (link.state()==CarLink.State.REMOTE) health.note("artwork unreadable");
            else fail(ex);
        }
        return null;
    }

    private static final int POLL_MS=1000, SEEK_SLACK_MS=4000;
    private final Runnable poll=new Runnable() {
        public void run() {
            if (closed) return;
            runCommand(0);
            if (!closed) worker.postDelayed(this,POLL_MS);
        }
    };
    private static final int MAX_MISSED_POLLS=5;
    private int misses;
    private boolean playing;
    private void runCommand(int cmd) {
        if (closed || !focused) return;
        try {
            if (cmd==SourceLifecycle.PLAY || cmd==SourceLifecycle.PAUSE) {
                // Separate commands on capable devices. Never toggle or retry on rejection.
                link.exchange(Iap.command(Iap.CONTROL,cmd));
            } else if (cmd!=0) player.control(cmd);
            refresh();
            updateRoute();
            misses=0;
        } catch (CarLink.Refused | PlayerSession.Unsettled ex) {
            // The link is intact. Keep the last published state; the next poll reads again,
            // but do not show stale metadata indefinitely.
            health.note(ex.getMessage());
            if (cmd!=0 && ex instanceof CarLink.Refused) listener.onNotice("The iPod refused that command.");
            if (cmd==0 && ++misses>=MAX_MISSED_POLLS) fail(ex);
        } catch (IOException | RuntimeException ex) { fail(ex); }
    }
    private void fail(Exception ex) {
        failure=ex;
        health.end(SessionHealth.Terminal.FAILED,ex);
        close();
    }
    private PlayerSession.Snapshot refresh() throws IOException {
        PlayerSession.Snapshot s=player.refresh();
        latest=s;
        playing=s.playing;
        health.metadata();
        health.frames(audio.frames());
        media.setMetadata(new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE,s.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST,s.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM,s.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION,s.durationMs).build());
        publishState();
        listener.onSnapshot(s);
        return s;
    }
    private void publishState() {
        PlayerSession.Snapshot s=latest;
        if (s==null || closed) return;
        media.setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE |
                PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS |
                PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP |
                (seekable ? PlaybackState.ACTION_SEEK_TO : 0))
            .setState(s.playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,
                s.elapsedMs,s.playing?1f:0f).build());
    }
    void route(PcmRoute.Factory streams,float level) throws IOException {
        if (!worker.getLooper().isCurrentThread() || !focused || audio.active())
            throw new IOException("audio not negotiated or busy");
        factory=streams;
        gain=level;
        updateRoute();
    }
    private PcmRoute.Factory factory;
    private float gain;
    private final PcmRoute audio;
    private void updateRoute() {
        if (!focused || closed || !lifecycle.audible() || factory==null || audioFailure!=null) return;
        try {
            int rate=link.effectiveRate();
            audio.apply(rate,gain);
            if (rate!=0) health.route((audio.frames()>0 ? "playing " : "open ")+rate+" Hz");
        } catch (IOException | RuntimeException ex) {
            audioFailure=ex;
            health.route("failed: "+ex.getMessage());
        }
    }
    boolean receivedPcm() { return audio.received(); }
    long frames() { return audio.frames(); }
    private void stopAudio() { audio.stop(); }
    public void close() {
        stopAudio();
        if (!worker.getLooper().isCurrentThread()) { worker.post(this::close); return; }
        if (closed) return;
        health.frames(audio.frames());
        health.end(SessionHealth.Terminal.CLOSED,null);
        closed=true;
        worker.removeCallbacks(poll);
        if (focused) manager.abandonAudioFocusRequest(focus);
        media.release();
        try { link.close(); } catch (IOException e) { failure=e; }
        listener.onClosed(health.terminal());
    }
}
