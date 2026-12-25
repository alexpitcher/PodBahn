package org.podbahn.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.IOException;
import java.util.*;

/**
 * A scripted iPod that misbehaves. Recoverable replies keep the session,
 * anything that leaves the stream ambiguous ends it. Nothing is ever resent.
 */
public class CarFaultTest {
    private final HidFraming hid=new HidFraming(new HidFraming.Definition(1,8));
    private final Deque<byte[]> incoming=new ArrayDeque<>();
    private final List<byte[]> sent=new ArrayList<>();
    private final Deque<List<byte[]>> script=new ArrayDeque<>();
    private final CarLink link=new CarLink(new CarLink.Reports() {
        private final List<byte[]> outgoing=new ArrayList<>();
        public void write(byte[] report,int ms) {
            outgoing.add(report);
            if ((report[1]&2)!=0) return;
            byte[] p=Iap.payload(hid.decode(outgoing));
            outgoing.clear();
            sent.add(p);
            if (!script.isEmpty()) for (byte[] frame:script.remove()) incoming.addAll(hid.encode(frame));
        }
        public byte[] read(int ms) throws IOException {
            if (incoming.isEmpty()) throw new java.net.SocketTimeoutException("silent");
            return incoming.remove();
        }
        public void close() { }
    },hid,hid);
    private final PlayerSession player=new PlayerSession(link);

    private void reply(byte[]... frames) { script.add(Arrays.asList(frames)); }
    private static byte[] ack(int command,int status) { return Iap.frame(4,0,1,status,0,command); }
    private static byte[] position(long i) {
        return Iap.frame(4,0,31,(int)(i>>>24)&255,(int)(i>>>16)&255,(int)(i>>>8)&255,(int)i&255);
    }
    private static byte[] text(int command,char c) { return Iap.frame(4,0,command+1,c,0); }
    private static byte[] status(int state) { return Iap.frame(4,0,29,0,0,3,232,0,0,0,10,state); }
    private void start() throws IOException {
        reply();
        reply(Iap.frame(0,16,4,1,9));
        link.identify();
        sent.clear();
    }
    private void snapshot(long index,long after) {
        reply(position(index));
        reply(text(Iap.TITLE,'t'));
        reply(text(Iap.ARTIST,'a'));
        reply(text(Iap.ALBUM,'b'));
        reply(status(1));
        reply(position(after));
    }

    @Test public void nothingQueuedGivesAnEmptySnapshotWithoutRecordQueries() throws IOException {
        start();
        reply(position(PlayerSession.NO_TRACK));
        reply(Iap.frame(4,0,29,255,255,255,255,255,255,255,255,0));
        PlayerSession.Snapshot s=player.refresh();
        assertEquals("",s.title);
        assertEquals(0,s.durationMs);
        assertFalse(s.playing);
        assertEquals(2,sent.size());
        assertEquals(CarLink.State.REMOTE,link.state());
    }
    @Test public void refusedControlIsSentOnceAndTheSessionSurvives() throws IOException {
        start();
        reply(ack(Iap.CONTROL,4));
        assertThrows(CarLink.Refused.class,()->link.exchange(Iap.command(Iap.CONTROL,10)));
        assertEquals(1,sent.size());
        assertEquals(CarLink.State.REMOTE,link.state());
        snapshot(0,0);
        assertEquals("t",player.refresh().title);
    }
    @Test public void refusedRecordQueryKeepsTheSession() throws IOException {
        start();
        reply(position(3));
        reply(ack(Iap.TITLE,4));
        assertThrows(CarLink.Refused.class,player::refresh);
        assertEquals(CarLink.State.REMOTE,link.state());
    }
    @Test public void refusedPageKeepsTheSession() throws IOException {
        start();
        reply(Iap.frame(4,0,25,0,0,0,1));
        reply(ack(0x1a,4));
        assertThrows(CarLink.Refused.class,()->new CarLibrary(link).page(CarLibrary.Category.ALBUM,0,1));
        assertEquals(CarLink.State.REMOTE,link.state());
    }
    @Test public void pendingIsNotMistakenForARefusal() throws IOException {
        start();
        reply(ack(Iap.CONTROL,6));
        assertThrows(IOException.class,()->link.exchange(Iap.command(Iap.CONTROL,10)));
        assertEquals(CarLink.State.CLOSED,link.state());
    }
    @Test public void refusalOfAnotherCommandEndsTheSession() throws IOException {
        start();
        reply(ack(Iap.JUMP,4));
        assertThrows(IOException.class,()->link.exchange(Iap.command(Iap.CONTROL,10)));
        assertEquals(CarLink.State.CLOSED,link.state());
    }
    @Test public void unpromptedIdentifyRequestEndsTheSession() throws IOException {
        start();
        reply(Iap.frame(0,0),position(0));
        assertThrows(IOException.class,player::refresh);
        assertEquals(CarLink.State.CLOSED,link.state());
    }
    @Test public void silenceEndsTheSessionWithoutResending() throws IOException {
        start();
        assertThrows(IOException.class,player::refresh);
        assertEquals(1,sent.size());
        assertEquals(CarLink.State.CLOSED,link.state());
    }
    @Test public void leftoverReplyIsNotAcceptedForTheNextCommand() throws IOException {
        start();
        reply(position(0),position(1));
        reply(text(Iap.TITLE,'t'));
        assertThrows(IOException.class,player::refresh);
        assertEquals(CarLink.State.CLOSED,link.state());
    }
    @Test public void lostFinalFragmentEndsTheSession() throws IOException {
        start();
        List<byte[]> parts=hid.encode(position(0));
        assertTrue(parts.size()>1);
        incoming.addAll(parts.subList(0,parts.size()-1));
        assertThrows(IOException.class,player::refresh);
        assertEquals(CarLink.State.CLOSED,link.state());
    }
    @Test public void oneQueueChangeIsReadAgain() throws IOException {
        start();
        snapshot(0,1);
        snapshot(1,1);
        assertEquals(1,player.refresh().index);
    }
    @Test public void constantQueueChangesAreUnsettledNotFatal() throws IOException {
        start();
        snapshot(0,1);
        snapshot(1,2);
        assertThrows(PlayerSession.Unsettled.class,player::refresh);
        assertEquals(CarLink.State.REMOTE,link.state());
    }
}
