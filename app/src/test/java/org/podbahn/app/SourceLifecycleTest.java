package org.podbahn.app;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.podbahn.app.SourceLifecycle.Focus.*;
import static org.podbahn.app.SourceLifecycle.PAUSE;
import static org.podbahn.app.SourceLifecycle.PLAY;

public class SourceLifecycleTest {
    /** A fake device, player and worker queue. Nothing runs until the test says so. */
    private static final class Fake implements SourceLifecycle.Port, SourceLifecycle.Scheduler {
        final ArrayDeque<Runnable> queue=new ArrayDeque<>();
        final List<Integer> sent=new ArrayList<>();
        boolean playing, seen, closed, routeOpen=true, unplugged;
        SourceLifecycle life=new SourceLifecycle(this,this);

        Fake(boolean playing) { this.playing=seen=playing; }
        @Override public void run(int command) {
            if (closed) return;
            if (unplugged) { close(); return; } // the pending request fails; nothing is retried
            if (command!=0) sent.add(command);
            if (command==PLAY) playing=true;
            if (command==PAUSE) playing=false;
            seen=playing;
            if (life.audible()) routeOpen=true;
        }
        @Override public boolean playing() { return seen; }
        @Override public void silence() { routeOpen=false; }
        @Override public void rebuildRoute() {}
        @Override public boolean closed() { return closed; }
        @Override public void close() { closed=true; routeOpen=false; }
        @Override public void post(Runnable task) { queue.add(task); }
        @Override public void postFirst(Runnable task) { queue.addFirst(task); }
        void drain() { while (!queue.isEmpty()) queue.remove().run(); }
        void focus(SourceLifecycle.Focus... changes) {
            for (SourceLifecycle.Focus change : changes) life.onFocus(change);
        }
    }

    @Test public void aBriefLossResumesOnlyWhatWasPlaying() {
        for (boolean playing : new boolean[]{true,false}) {
            Fake f=new Fake(playing);
            f.focus(TRANSIENT_LOSS);
            f.drain();
            assertFalse(f.playing);
            assertFalse(f.routeOpen);
            f.focus(GAIN,GAIN);
            f.drain();
            assertEquals(playing,f.playing);
            assertTrue(f.routeOpen);
            assertEquals(playing ? java.util.Arrays.asList(PAUSE,PLAY) : java.util.Collections.emptyList(),f.sent);
        }
    }
    @Test public void pausingDuringAnInterruptionWins() {
        Fake f=new Fake(true);
        f.focus(TRANSIENT_LOSS);
        f.drain();
        f.life.onPause();
        f.focus(GAIN);
        f.drain();
        assertFalse(f.playing);
    }
    /** Issue #29: the worker has not reconciled either focus change yet when the person presses twice. */
    @Test public void theNewestIntentWinsAroundARapidRegain() {
        for (boolean lastIsPause : new boolean[]{true,false}) {
            Fake f=new Fake(true);
            f.focus(TRANSIENT_LOSS);
            if (lastIsPause) f.life.onPlay(); else f.life.onPause();
            f.focus(GAIN);
            if (lastIsPause) f.life.onPause(); else f.life.onPlay();
            f.drain();
            assertEquals(!lastIsPause,f.playing);
            assertEquals((int)(lastIsPause ? PAUSE : PLAY),(int)f.sent.get(f.sent.size()-1));
            assertFalse("opposite command after the last request",
                f.sent.contains(lastIsPause ? PLAY : PAUSE));
            assertTrue(f.routeOpen);
        }
    }
    @Test public void permanentLossClosesAndStaysClosed() {
        Fake f=new Fake(true);
        f.focus(LOSS,GAIN);
        f.drain();
        assertTrue(f.closed);
        assertFalse(f.playing);
        assertEquals(java.util.Arrays.asList(PAUSE),f.sent);
    }
    @Test public void aSecondLossBeforeTheWorkerRunsDoesNotResume() {
        Fake f=new Fake(true);
        f.focus(TRANSIENT_LOSS,GAIN,TRANSIENT_LOSS);
        f.drain();
        assertFalse(f.playing);
        assertFalse(f.routeOpen);
    }
    @Test public void aBlinkShorterThanTheQueueStillReopensAudio() {
        Fake f=new Fake(true);
        f.focus(TRANSIENT_LOSS,GAIN);
        f.drain();
        assertTrue(f.playing);
        assertTrue(f.routeOpen);
    }
    @Test public void unplugWithARequestPendingSendsNothingMore() {
        Fake f=new Fake(true);
        f.focus(TRANSIENT_LOSS);
        f.unplugged=true;
        f.drain();
        f.focus(GAIN);
        f.life.onSkip(Iap.NEXT);
        f.drain();
        assertTrue(f.closed);
        assertTrue(f.sent.isEmpty());
    }
    @Test public void oldCallbacksCannotTouchANewSession() {
        Fake old=new Fake(true);
        old.focus(TRANSIENT_LOSS); // still queued
        old.life.onDetach();
        Fake fresh=new Fake(true);
        old.focus(GAIN,LOSS);
        old.life.onPlay();
        old.life.onPause();
        old.life.onSkip(Iap.NEXT);
        old.life.onStop();
        old.drain();
        assertTrue(old.sent.isEmpty());
        assertTrue(fresh.sent.isEmpty());
        assertTrue(fresh.playing && fresh.routeOpen && !fresh.closed && fresh.queue.isEmpty());
    }

    private static final String[] EVENTS={"TRANSIENT","GAIN","LOSS","PLAY","PAUSE","NEXT","PREVIOUS","DETACH","RUN","RUN","RUN"};

    @Test public void seededEventPermutations() {
        for (long seed=0;seed<5000;seed++) {
            Random random=new Random(seed);
            List<String> sequence=new ArrayList<>();
            for (int i=random.nextInt(14)+1;i>0;i--) {
                String event=EVENTS[random.nextInt(EVENTS.length)];
                // Permanent loss and unplug end a run early, so keep them rarer.
                if ((event.equals("LOSS") || event.equals("DETACH")) && random.nextInt(3)!=0) event="RUN";
                sequence.add(event);
            }
            boolean startPlaying=random.nextBoolean();
            try {
                check(startPlaying,sequence);
            } catch (AssertionError e) {
                String failing="seed "+seed+", playing="+startPlaying+", "+sequence;
                System.out.println(failing);
                throw new AssertionError(failing+": "+e.getMessage(),e);
            }
        }
    }
    private static void check(boolean startPlaying,List<String> sequence) {
        Fake f=new Fake(startPlaying);
        boolean held=true, lost=false, detached=false;
        int nexts=0, previouses=0, plays=0;
        for (String event : sequence) {
            boolean wasClosed=f.closed;
            int before=f.sent.size();
            switch (event) {
                case "TRANSIENT": f.focus(TRANSIENT_LOSS); if (!lost) held=false; break;
                case "GAIN": f.focus(GAIN); if (!lost) held=true; break;
                case "LOSS": f.focus(LOSS); lost=true; held=false; break;
                case "PLAY": plays++; f.life.onPlay(); break;
                case "PAUSE": f.life.onPause(); break;
                case "NEXT": nexts++; f.life.onSkip(Iap.NEXT); break;
                case "PREVIOUS": previouses++; f.life.onSkip(Iap.PREVIOUS); break;
                case "DETACH": detached=true; f.life.onDetach(); break;
                default: if (!f.queue.isEmpty()) f.queue.remove().run();
            }
            if (wasClosed) assertEquals("sent after close",before,f.sent.size());
        }
        f.drain();
        assertTrue("skip repeated",java.util.Collections.frequency(f.sent,Iap.NEXT)<=nexts);
        assertTrue("skip repeated",java.util.Collections.frequency(f.sent,Iap.PREVIOUS)<=previouses);
        assertFalse("blind toggle",f.sent.contains(Iap.TOGGLE));
        if (!startPlaying && plays==0) assertFalse("started a paused device",f.sent.contains(PLAY));
        if (lost || detached) assertTrue("still open",f.closed);
        else {
            assertFalse(f.closed);
            assertEquals("route",held,f.routeOpen);
            if (!held) assertFalse("playing without focus",f.playing);
        }
    }
}
