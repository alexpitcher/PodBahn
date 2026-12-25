package org.podbahn.app;

import android.content.*;
import android.hardware.usb.*;
import android.media.*;
import android.media.session.*;
import android.os.Handler;
import androidx.core.content.ContextCompat;
import java.io.IOException;

/** One explicit source selection per connection. Bind on a dedicated HandlerThread. */
final class CarSource implements AutoCloseable {
    private final Context context;
    private final Handler worker;
    private final AudioManager manager;
    private final AudioFocusRequest focus;
    private final MediaSession media;
    private final CarLink link;
    final CarLibrary library;
    private final PlayerSession player;
    private final SourceLifecycle lifecycle;
    private final UsbDevice device;
    private final BroadcastReceiver detach=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent intent) {
            if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(intent.getAction())
                    && device.equals(intent.getParcelableExtra(UsbManager.EXTRA_DEVICE))) lifecycle.onDetach();
        }
    };
    private boolean registered, closed, focused;
    private volatile Exception failure;
    MediaSession.Token token() { return media.getSessionToken(); }
    Exception failure() { return failure; }

    CarSource(Context context, Handler worker, UsbDevice device, CarLink link) {
        this.context=context.getApplicationContext();
        this.worker=worker;
        this.device=device;
        this.link=link;
        library=new CarLibrary(link);
        player=new PlayerSession(link);
        audio=new PcmRoute(rate -> UsbPcm.open(this.context,input,output,rate),ex -> {
            failure=ex;
            worker.post(this::close);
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
        manager=context.getSystemService(AudioManager.class);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(UsbPcm.attributes())
            .setOnAudioFocusChangeListener(change -> lifecycle.onFocus(
                    change==AudioManager.AUDIOFOCUS_GAIN ? SourceLifecycle.Focus.GAIN
                    : change==AudioManager.AUDIOFOCUS_LOSS ? SourceLifecycle.Focus.LOSS
                    : SourceLifecycle.Focus.TRANSIENT_LOSS),
                new Handler(android.os.Looper.getMainLooper())).build();
        media=new MediaSession(context,"PodBahn USB");
        media.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { lifecycle.onPlay(); }
            @Override public void onPause() { lifecycle.onPause(); }
            @Override public void onSkipToNext() { lifecycle.onSkip(Iap.NEXT); }
            @Override public void onSkipToPrevious() { lifecycle.onSkip(Iap.PREVIOUS); }
            @Override public void onStop() { lifecycle.onStop(); }
        },worker);
    }
    PlayerSession.Snapshot select(int requestedRate) throws IOException {
        if (closed || registered || !worker.getLooper().isCurrentThread())
            throw new IllegalStateException("select once on source worker");
        try {
            if (device!=null) ContextCompat.registerReceiver(context,detach,new IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED),
                null,new Handler(android.os.Looper.getMainLooper()),ContextCompat.RECEIVER_NOT_EXPORTED);
            registered=true;
            link.identify(requestedRate);
            PlayerSession.Snapshot initial=refresh();
            focused=manager.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            if (!focused) throw new IOException("focus denied");
            media.setActive(true);
            worker.postDelayed(poll,1500);
            return initial;
        } catch (IOException | RuntimeException e) { close(); throw e; }
    }
    private final Runnable poll=new Runnable() {
        public void run() {
            if (closed) return;
            runCommand(0);
            if (!closed) worker.postDelayed(this,1500);
        }
    };
    private static final int MAX_MISSED_POLLS=5;
    private int misses;
    private boolean playing;
    private void runCommand(int cmd) {
        if (closed || !focused) return;
        try {
            if (cmd==10 || cmd==11) {
                // Separate commands on capable devices. Never toggle or retry on rejection.
                link.exchange(Iap.command(Iap.CONTROL,cmd));
            } else if (cmd!=0) player.control(cmd);
            refresh();
            updateRoute();
            misses=0;
        } catch (CarLink.Refused | PlayerSession.Unsettled ex) {
            // The link is intact. Keep the last published state; the next poll reads again,
            // but do not show stale metadata indefinitely.
            android.util.Log.i("PodBahn",ex.getMessage());
            if (cmd==0 && ++misses>=MAX_MISSED_POLLS) { failure=ex; close(); }
        } catch (IOException | RuntimeException ex) { failure=ex; close(); }
    }
    private PlayerSession.Snapshot refresh() throws IOException {
        PlayerSession.Snapshot s=player.refresh();
        playing=s.playing;
        media.setMetadata(new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE,s.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST,s.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM,s.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION,s.durationMs).build());
        media.setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE |
                PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS |
                PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP)
            .setState(s.playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,
                s.elapsedMs,s.playing?1f:0f).build());
        return s;
    }
    void route(AudioDeviceInfo input,AudioDeviceInfo output,float gain) throws IOException {
        if (!worker.getLooper().isCurrentThread() || !focused || audio.active())
            throw new IOException("audio not negotiated or busy");
        this.input=input;
        this.output=output;
        this.gain=gain;
        updateRoute();
    }
    private AudioDeviceInfo input,output;
    private float gain;
    private final PcmRoute audio;
    private void updateRoute() throws IOException {
        if (focused && !closed && lifecycle.audible() && input!=null) audio.apply(link.effectiveRate(),gain);
    }
    boolean receivedPcm() { return audio.received(); }
    private void stopAudio() { audio.stop(); }
    public void close() {
        stopAudio();
        if (!worker.getLooper().isCurrentThread()) { worker.post(this::close); return; }
        if (closed) return;
        closed=true;
        worker.removeCallbacks(poll);
        if (registered && device!=null) context.unregisterReceiver(detach);
        if (focused) manager.abandonAudioFocusRequest(focus);
        media.release();
        try { link.close(); } catch (IOException e) { failure=e; }
    }
}
