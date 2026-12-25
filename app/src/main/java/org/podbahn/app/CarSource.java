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
    private final UsbDevice device;
    private final BroadcastReceiver detach=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent intent) {
            if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(intent.getAction())
                    && device.equals(intent.getParcelableExtra(UsbManager.EXTRA_DEVICE))) close();
        }
    };
    private boolean registered, closed, focused;
    private volatile UsbPcm pcm;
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
        manager=context.getSystemService(AudioManager.class);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(UsbPcm.attributes())
            .setOnAudioFocusChangeListener(change -> {
                if (change==AudioManager.AUDIOFOCUS_GAIN) {
                    worker.post(this::endInterruption);
                    return;
                }
                // Silence immediately even if the worker is waiting for a USB reply.
                stopAudio();
                if (change==AudioManager.AUDIOFOCUS_LOSS) worker.postAtFrontOfQueue(() -> {
                    runCommand(11);
                    close();
                });
                else worker.postAtFrontOfQueue(this::beginInterruption);
            },new Handler(android.os.Looper.getMainLooper())).build();
        media=new MediaSession(context,"PodBahn USB");
        media.setCallback(new MediaSession.Callback() {
            // During an interruption, only remember what to do when it ends.
            @Override public void onPlay() { if (interrupted) resumeAfter=true; else runCommand(10); }
            @Override public void onPause() { if (interrupted) resumeAfter=false; else runCommand(11); }
            @Override public void onSkipToNext() { runCommand(Iap.NEXT); }
            @Override public void onSkipToPrevious() { runCommand(Iap.PREVIOUS); }
            @Override public void onStop() { runCommand(11); close(); }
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
    private boolean interrupted, resumeAfter, playing;
    /** A prompt or call. Pause, keep the session, and resume only what was playing. */
    private void beginInterruption() {
        if (closed || interrupted) return;
        interrupted=true; // First, so this read cannot reopen the audio route.
        runCommand(0);
        resumeAfter=playing;
        if (playing) runCommand(11);
    }
    private void endInterruption() {
        if (closed || !interrupted) return;
        interrupted=false;
        runningRate=0; // The stopped recorder is never reused.
        runCommand(resumeAfter?10:0);
    }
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
        if (!worker.getLooper().isCurrentThread() || !focused || pcm!=null)
            throw new IOException("audio not negotiated or busy");
        this.input=input;
        this.output=output;
        this.gain=gain;
        updateRoute();
    }
    private AudioDeviceInfo input,output;
    private float gain;
    private int runningRate;
    private Thread audioThread;
    private void updateRoute() throws IOException {
        int rate=link.effectiveRate();
        if (!focused || closed || interrupted || input==null || rate==0 || rate==runningRate) return;
        if (pcm!=null) {
            pcm.stop();
            try { audioThread.join(1200); }
            catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IOException("audio restart interrupted",ex);
            }
            if (audioThread.isAlive()) throw new IOException("previous route still open");
        }
        UsbPcm stream=new UsbPcm(context,input,output,rate);
        runningRate=rate;
        pcm=stream;
        audioThread=new Thread(() -> {
            try (UsbPcm owned=stream) {
                owned.setGain(gain);
                owned.pump();
            } catch (RuntimeException | IOException ex) {
                failure=ex;
                worker.post(this::close);
            }
        },"PodBahn PCM");
        audioThread.start();
    }
    boolean receivedPcm() {
        UsbPcm current=pcm;
        return current!=null && current.received;
    }
    private void stopAudio() {
        if (pcm!=null) pcm.stop();
    }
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
