package org.podbahn.app;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.podbahn.app.SourceLifecycle.Focus.*;

/** SourceLifecycle driving a real PcmRoute over fake streams, wired the way CarSource wires them. */
public class FocusRouteTest {
    private static final class Source implements SourceLifecycle.Port, SourceLifecycle.Scheduler {
        private final class Stream implements PcmRoute.Stream {
            private final CountDownLatch stopped=new CountDownLatch(1), released=new CountDownLatch(1);
            boolean stopped() { return stopped.getCount()==0; }
            @Override public void setGain(float level) {}
            @Override public void pump() {
                try { assertTrue(stopped.await(10,TimeUnit.SECONDS)); }
                catch (InterruptedException e) { throw new AssertionError(e); }
            }
            @Override public void stop() { stopped.countDown(); }
            @Override public boolean received() { return true; }
            @Override public void close() {
                synchronized(Source.this) { open--; }
                released.countDown();
            }
        }
        final ArrayDeque<Runnable> queue=new ArrayDeque<>();
        final List<Stream> streams=new ArrayList<>();
        final List<Integer> sent=new ArrayList<>();
        int open, mostOpen;
        boolean playing=true, closed;
        Runnable whileOpening;
        final PcmRoute route=new PcmRoute(rate -> {
            assertEquals(44100,rate);
            if (whileOpening!=null) {
                Runnable now=whileOpening;
                whileOpening=null;
                now.run();
            }
            Stream stream=new Stream();
            synchronized(this) { mostOpen=Math.max(mostOpen,++open); }
            streams.add(stream);
            return stream;
        },ex -> { throw new AssertionError(ex); },5000);
        final SourceLifecycle life=new SourceLifecycle(this,this);

        @Override public void run(int command) {
            if (closed) return;
            if (command!=0) sent.add(command);
            if (command==SourceLifecycle.PLAY) playing=true;
            if (command==SourceLifecycle.PAUSE) playing=false;
            update();
        }
        void update() {
            if (closed || !life.audible()) return;
            try { route.apply(44100,1); }
            catch (IOException e) { throw new AssertionError(e); }
        }
        @Override public boolean playing() { return playing; }
        @Override public void silence() { route.stop(); }
        @Override public void rebuildRoute() { route.rebuild(); }
        @Override public boolean closed() { return closed; }
        @Override public void close() { route.stop(); closed=true; }
        @Override public void post(Runnable task) { queue.add(task); }
        @Override public void postFirst(Runnable task) { queue.addFirst(task); }
        void focus(SourceLifecycle.Focus... changes) {
            for (SourceLifecycle.Focus change : changes) life.onFocus(change);
        }
        void drain() { while (!queue.isEmpty()) queue.remove().run(); }
        /** Streams still running, after every stopped one has released its devices. */
        int live() throws InterruptedException {
            int live=0;
            for (Stream stream : streams) {
                if (stream.stopped()) assertTrue(stream.released.await(5,TimeUnit.SECONDS));
                else live++;
            }
            return live;
        }
    }
    private static Source started() {
        Source s=new Source();
        s.update();
        return s;
    }

    @Test public void regainingFocusOpensExactlyOneFreshStream() throws Exception {
        for (boolean blink : new boolean[]{false,true}) {
            Source s=started();
            s.focus(TRANSIENT_LOSS);
            if (!blink) {
                s.drain();
                assertEquals(0,s.live());
            }
            s.focus(GAIN);
            s.drain();
            s.update(); // a later poll at the same rate changes nothing
            assertEquals(2,s.streams.size());
            assertEquals(1,s.live());
            assertEquals("no overlap",1,s.mostOpen);
            assertTrue(s.playing);
            s.route.stop();
        }
    }
    @Test public void aUserPauseDuringTheLossIsNotResumed() throws Exception {
        Source s=started();
        s.focus(TRANSIENT_LOSS);
        s.drain();
        s.life.onPause();
        s.focus(GAIN);
        s.drain();
        assertFalse(s.playing);
        assertFalse(s.sent.contains(SourceLifecycle.PLAY));
        assertEquals(1,s.live());
        assertEquals(1,s.mostOpen);
        s.route.stop();
    }
    @Test public void detachDuringTheLossOpensNothingAgain() throws Exception {
        Source s=started();
        s.focus(TRANSIENT_LOSS);
        s.drain();
        s.life.onDetach();
        s.focus(GAIN);
        s.life.onPlay();
        s.drain();
        assertEquals(1,s.streams.size());
        assertEquals(0,s.live());
        assertFalse(s.sent.contains(SourceLifecycle.PLAY));
    }
    @Test public void aStreamOpenedAsFocusWentIsStopped() throws Exception {
        Source s=new Source();
        s.whileOpening=() -> s.focus(TRANSIENT_LOSS);
        s.update();
        s.drain();
        assertEquals(0,s.live());
        s.focus(GAIN);
        s.drain();
        assertEquals(1,s.live());
        assertEquals(1,s.mostOpen);
        s.route.stop();
    }
}
