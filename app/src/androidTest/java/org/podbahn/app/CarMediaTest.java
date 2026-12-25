package org.podbahn.app;

import android.content.Context;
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
        public void write(byte[] r,int ms) throws IOException {
            byte[] f=hid.decode(Collections.singletonList(r));
            byte[] p=Iap.payload(f);
            if (p[0]==0 && p[1]==1) return;
            replies.addAll(hid.encode(p[0]==0?Iap.frame(0,16,4,1,9):demo.exchange(f)));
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
