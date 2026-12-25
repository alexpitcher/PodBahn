package org.podbahn.app;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class PcmTest {
    /** Fake devices and clock. The pump stops after the clock has idled enough times. */
    private static final class Rig implements PcmPump.Capture, PcmPump.Sink, PcmPump.Clock {
        final ArrayDeque<short[]> input=new ArrayDeque<>();
        final List<Short> output=new ArrayList<>();
        final ArrayDeque<Integer> accepts=new ArrayDeque<>(); // per write; then everything
        PcmPump pump=new PcmPump(this,this,this);
        long millis;
        int writes, released, idleLimit=3, idles;
        boolean inRouted=true, outRouted=true;
        int loseRouteAfterWrites=-1, readFailure;

        @Override public void start() {}
        @Override public boolean routed() { return inRouted && outRouted; }
        @Override public int read(short[] into) {
            if (input.isEmpty()) return readFailure;
            short[] next=input.remove();
            System.arraycopy(next,0,into,0,next.length);
            return next.length;
        }
        @Override public int write(short[] from,int offset,int count) {
            int n=Math.min(count,accepts.isEmpty() ? count : accepts.remove());
            writes++;
            for (int i=0;i<n;i++) output.add(from[offset+i]);
            if (writes==loseRouteAfterWrites) outRouted=false;
            return n;
        }
        @Override public void release() { released++; }
        @Override public void sleep(long ms) {
            millis+=ms;
            if (++idles>=idleLimit) pump.stop();
        }
    }
    private static short[] tone(int from,int count) {
        short[] s=new short[count];
        for (int i=0;i<count;i++) s[i]=(short)(from+i);
        return s;
    }
    private static List<Short> samples(short[]... blocks) {
        List<Short> all=new ArrayList<>();
        for (short[] block : blocks) for (short s : block) all.add(s);
        return all;
    }

    @Test public void shortReadsAndPartialWritesKeepEverySampleInOrder() throws IOException {
        Rig rig=new Rig();
        rig.input.add(tone(1,2));
        rig.input.add(tone(3,6));
        for (int n : new int[]{1,0,1,2,0,4}) rig.accepts.add(n);
        rig.pump.setGain(1);
        rig.pump.pump();
        assertEquals(samples(tone(1,8)),rig.output);
        assertTrue(rig.pump.received());
        assertEquals("idle time comes from the clock",rig.idles*5L,rig.millis);
    }
    @Test public void zeroGainWritesOnlyZeros() throws IOException {
        Rig rig=new Rig();
        rig.input.add(new short[]{Short.MAX_VALUE,Short.MIN_VALUE,1234,-1234});
        rig.pump.pump(); // gain starts at zero
        assertEquals(samples(new short[4]),rig.output);
    }
    @Test public void noProgressEndsOnlyWhenStopped() throws IOException {
        Rig rig=new Rig();
        rig.idleLimit=1000;
        rig.pump.pump();
        assertEquals(5000,rig.millis);
        assertTrue(rig.output.isEmpty());
        Rig stalled=new Rig();
        stalled.input.add(tone(1,4));
        for (int i=0;i<10;i++) stalled.accepts.add(0);
        stalled.pump.setGain(1);
        stalled.pump.pump();
        assertTrue(stalled.output.isEmpty());
        stalled.pump.pump(); // a stopped stream is never restarted
        assertEquals(3,stalled.writes);
    }
    @Test public void nothingIsForwardedAfterTheRouteGoes() {
        Rig rig=new Rig();
        rig.input.add(tone(1,8));
        rig.input.add(tone(9,8));
        rig.accepts.add(2);
        rig.accepts.add(2);
        rig.loseRouteAfterWrites=2; // mid-buffer
        rig.pump.setGain(1);
        assertThrows(IOException.class,rig.pump::pump);
        assertEquals(samples(tone(1,4)),rig.output);
    }
    @Test public void brokenCapturesAndSinksFail() {
        Rig odd=new Rig();
        odd.input.add(tone(1,3));
        assertThrows(IOException.class,odd.pump::pump);
        Rig stopped=new Rig();
        stopped.readFailure=-3;
        assertThrows(IOException.class,stopped.pump::pump);
        Rig sink=new Rig();
        sink.input.add(tone(1,4));
        sink.accepts.add(-6);
        assertThrows(IOException.class,sink.pump::pump);
    }

    /** A stream that runs until stopped, counting how many are alive. */
    private static final class Fake implements PcmRoute.Stream {
        static final class Log {
            int live, most;
            final List<Integer> opened=new ArrayList<>();
        }
        private final Log log;
        private final CountDownLatch end=new CountDownLatch(1), release;
        final CountDownLatch done=new CountDownLatch(1);
        Fake(Log log,int rate,boolean stalls) {
            this.log=log;
            release=stalls ? new CountDownLatch(1) : end;
            synchronized(log) {
                log.opened.add(rate);
                log.most=Math.max(log.most,++log.live);
            }
        }
        @Override public void setGain(float level) {}
        @Override public void pump() {
            try { release.await(10,TimeUnit.SECONDS); }
            catch (InterruptedException e) { throw new AssertionError(e); }
        }
        @Override public void stop() { end.countDown(); }
        @Override public boolean received() { return true; }
        @Override public void close() {
            synchronized(log) { log.live--; }
            done.countDown();
        }
    }

    @Test public void rateChangesReplaceTheOneStream() throws Exception {
        Fake.Log log=new Fake.Log();
        List<Fake> streams=new ArrayList<>();
        PcmRoute route=new PcmRoute(rate -> {
            Fake f=new Fake(log,rate,false);
            streams.add(f);
            return f;
        },ex -> { throw new AssertionError(ex); },5000);
        route.apply(0,1);
        assertTrue(log.opened.isEmpty());
        route.apply(44100,1);
        route.apply(48000,1);
        route.apply(44100,1);
        // Resuming without fresh attributes presents the same rate, or none: nothing restarts.
        route.apply(44100,1);
        route.apply(0,1);
        assertThrows(IOException.class,() -> route.apply(32000,1));
        assertEquals(java.util.Arrays.asList(44100,48000,44100),log.opened);
        assertEquals(1,log.most);
        route.stop();
        assertTrue(streams.get(2).done.await(5,TimeUnit.SECONDS));
        assertEquals(0,log.live);
    }
    @Test public void aStalledSinkBoundsTheRestart() throws Exception {
        Fake.Log log=new Fake.Log();
        Fake stalled=new Fake(log,44100,true);
        AtomicReference<Exception> failed=new AtomicReference<>();
        PcmRoute route=new PcmRoute(rate -> stalled,failed::set,50);
        route.apply(44100,1);
        long began=System.nanoTime();
        IOException e=assertThrows(IOException.class,() -> route.apply(48000,1));
        assertTrue(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime()-began)<5);
        assertEquals("previous route still open",e.getMessage());
        assertEquals("no second stream",1,log.opened.size());
        stalled.release.countDown();
        assertTrue(stalled.done.await(5,TimeUnit.SECONDS));
    }
}
