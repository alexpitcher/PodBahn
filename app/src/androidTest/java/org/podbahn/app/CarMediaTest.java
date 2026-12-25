package org.podbahn.app;

import android.content.Context;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

/** Android framework transport controls over real codecs and a synthetic report peer. */
public class CarMediaTest {
    private static final class Peer implements CarLink.Reports {
        final HidFraming hid=new HidFraming(new HidFraming.Definition(1,32));
        final DemoTransport demo=new DemoTransport(()->0L);
        final ArrayDeque<byte[]> replies=new ArrayDeque<>();
        volatile boolean closed;
        volatile boolean refusePlay, refuseStatus, idle;
        volatile int refused;
        public void write(byte[] r,int ms) throws IOException {
            byte[] f=hid.decode(Collections.singletonList(r));
            byte[] p=Iap.payload(f);
            if (p[0]==0 && p[1]==1) return;
            byte[] reply;
            if (p[0]==0) reply=Iap.frame(0,16,4,1,9);
            else if (refusePlay && Iap.u(p[2])==Iap.CONTROL && Iap.u(p[3])==10) {
                refused++;
                reply=Iap.frame(4,0,1,4,0,Iap.CONTROL);
            } else if (refuseStatus && Iap.u(p[2])==Iap.STATUS) reply=Iap.frame(4,0,1,4,0,Iap.STATUS);
            else if (idle && Iap.u(p[2])==Iap.POSITION) reply=Iap.frame(4,0,31,255,255,255,255);
            else reply=demo.exchange(f);
            replies.addAll(hid.encode(reply));
        }
        public byte[] read(int ms) { return replies.remove(); }
        public void close() { closed=true; }
    }
    private void await(MediaController c,int state,String title) {
        long end=SystemClock.elapsedRealtime()+5000;
        do {
            if (c.getPlaybackState()!=null && c.getPlaybackState().getState()==state &&
                c.getMetadata()!=null && title.equals(c.getMetadata().getString(MediaMetadata.METADATA_KEY_TITLE))) return;
            SystemClock.sleep(50);
        } while (SystemClock.elapsedRealtime()<end);
        fail("Missing media transition to "+state+" / "+title);
    }
    private interface Scenario {
        void run(Context context,Peer peer,CarSource source,MediaController controller) throws Exception;
    }
    private void session(Peer peer,Scenario scenario) throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        try (ActivityScenario<MainActivity> activity=ActivityScenario.launch(MainActivity.class)) {
            HandlerThread t=new HandlerThread("car-media");
            t.start();
            Handler worker=new Handler(t.getLooper());
            CarSource source=new CarSource(context,worker,null,new CarLink(peer,peer.hid,peer.hid));
            try {
                FutureTask<PlayerSession.Snapshot> start=new FutureTask<>(()->source.select(0));
                worker.post(start);
                start.get(10,TimeUnit.SECONDS);
                scenario.run(context,peer,source,new MediaController(context,source.token()));
            } finally {
                source.close();
                t.quitSafely();
                t.join(5000);
            }
            assertTrue(peer.closed);
        }
    }
    @Test public void refusedPlayLeavesTheSessionUsable() throws Exception {
        Peer peer=new Peer();
        peer.refusePlay=true;
        session(peer,(context,p,source,controller)->{
            controller.getTransportControls().play();
            controller.getTransportControls().skipToNext();
            await(controller,PlaybackState.STATE_PAUSED,"After the Rain");
            assertEquals(1,p.refused);
            assertFalse(p.closed);
            assertNull(source.failure());
        });
    }
    @Test public void persistentlyRefusedPollsEndTheSession() throws Exception {
        session(new Peer(),(context,p,source,controller)->{
            p.refuseStatus=true;
            long end=SystemClock.elapsedRealtime()+20000;
            while (!p.closed && SystemClock.elapsedRealtime()<end) SystemClock.sleep(100);
            assertTrue(p.closed);
            assertTrue(source.failure() instanceof CarLink.Refused);
        });
    }
    @Test public void idleDeviceCanBeSelected() throws Exception {
        Peer peer=new Peer();
        peer.idle=true;
        session(peer,(context,p,source,controller)->{
            await(controller,PlaybackState.STATE_PAUSED,"");
            assertFalse(p.closed);
            assertNull(source.failure());
        });
    }
    private void interrupt(Context context,Runnable during) {
        AudioManager audio=context.getSystemService(AudioManager.class);
        AudioFocusRequest prompt=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setOnAudioFocusChangeListener(change -> { }).build();
        assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED,audio.requestAudioFocus(prompt));
        try { during.run(); } finally { audio.abandonAudioFocusRequest(prompt); }
    }
    @Test public void briefFocusLossPausesThenResumes() throws Exception {
        session(new Peer(),(context,p,source,controller)->{
            controller.getTransportControls().play();
            await(controller,PlaybackState.STATE_PLAYING,"Northbound");
            interrupt(context,()->await(controller,PlaybackState.STATE_PAUSED,"Northbound"));
            await(controller,PlaybackState.STATE_PLAYING,"Northbound");
            assertFalse(p.closed);
        });
    }
    @Test public void briefFocusLossDoesNotStartAPausedDevice() throws Exception {
        session(new Peer(),(context,p,source,controller)->{
            interrupt(context,()->SystemClock.sleep(1000));
            SystemClock.sleep(2500);
            assertEquals(PlaybackState.STATE_PAUSED,controller.getPlaybackState().getState());
            assertFalse(p.closed);
        });
    }
    @Test public void losingAudioFocusReleasesTheDevice() throws Exception {
        session(new Peer(),(context,p,source,controller)->{
            AudioManager audio=context.getSystemService(AudioManager.class);
            AudioFocusRequest other=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setOnAudioFocusChangeListener(change -> { }).build();
            assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED,audio.requestAudioFocus(other));
            try {
                long end=SystemClock.elapsedRealtime()+5000;
                while (!p.closed && SystemClock.elapsedRealtime()<end) SystemClock.sleep(50);
                assertTrue(p.closed);
            } finally { audio.abandonAudioFocusRequest(other); }
        });
    }
    @Test public void remoteControl() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        try (ActivityScenario<MainActivity> activity=ActivityScenario.launch(MainActivity.class)) {
            HandlerThread t=new HandlerThread("car-media");
            t.start();
            Handler worker=new Handler(t.getLooper());
            Peer peer=new Peer();
            CarSource source=new CarSource(context,worker,null,new CarLink(peer,peer.hid,peer.hid));
            try {
                FutureTask<PlayerSession.Snapshot> start=new FutureTask<>(()->source.select(0));
                worker.post(start);
                assertFalse(start.get(10,TimeUnit.SECONDS).playing);
                MediaController controller=new MediaController(context,source.token());
                MediaController.TransportControls keys=controller.getTransportControls();
                await(controller,PlaybackState.STATE_PAUSED,"Northbound");
                keys.play();
                keys.play();
                keys.skipToNext();
                await(controller,PlaybackState.STATE_PLAYING,"After the Rain");
                keys.pause();
                keys.skipToPrevious();
                await(controller,PlaybackState.STATE_PAUSED,"Northbound");
                assertNull(source.failure());
            } finally {
                source.close();
                t.quitSafely();
                t.join(5000);
            }
            assertTrue(peer.closed);
        }
    }
}
