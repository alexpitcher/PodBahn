package org.podbahn.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.IOException;
import java.util.*;

public class CarLinkTest {
    private final HidFraming input=new HidFraming(new HidFraming.Definition(1,8));
    private final HidFraming output=new HidFraming(new HidFraming.Definition(2,32));
    private final Deque<byte[]> incoming=new ArrayDeque<>();
    private final List<byte[]> sent=new ArrayList<>();
    private boolean closed;
    private final CarLink link=new CarLink(new CarLink.Reports() {
        public void write(byte[] report,int ms) {
            assertTrue(ms>0 && ms<=8000);
            sent.add(Iap.payload(output.decode(Collections.singletonList(report))));
        }
        public byte[] read(int ms) throws IOException {
            assertTrue(ms>0 && ms<=8000);
            if (incoming.isEmpty()) throw new IOException("detached");
            return incoming.remove();
        }
        public void close() { closed=true; }
    },input,output);
    private void add(int... p) { incoming.addAll(input.encode(Iap.frame(p))); }
    private void start() throws IOException {
        add(0,16,4,1,9);
        assertEquals(265,link.identify());
        assertEquals(2,sent.size());
        assertArrayEquals(new byte[]{0,1,4},sent.get(0));
    }
    @Test public void pageWithNotification() throws IOException {
        start();
        add(4,0,25,0,0,2,0);
        add(4,0,27,0,0,1,0,65,0);
        add(4,0,39,1);
        add(4,0,27,0,0,1,1,66,0);
        assertEquals(Arrays.asList("A","B"),new CarLibrary(link).page(CarLibrary.Category.ALBUM,256,2));
        assertArrayEquals(new byte[]{4,0,26,3,0,0,1,0,0,0,0,2},sent.get(3));
        assertTrue(link.takeChange());
        assertFalse(link.takeChange());
    }
    @Test public void authStopsWrites() {
        add(0,20);
        assertThrows(IOException.class,link::identify);
        assertEquals(CarLink.State.AUTH_REQUIRED,link.state());
        assertTrue(closed);
        assertThrows(IOException.class,()->link.exchange(Iap.command(28)));
        assertEquals(2,sent.size());
    }
    @Test public void audioHandshake() throws IOException {
        add(0,2,0,19);
        add(10,2);
        add(0,2,0,5);
        add(10,4,0,0,172,68);
        add(0,16,4,1,9);
        link.identify(44100);
        assertEquals(44100,link.rate());
        assertArrayEquals(new byte[]{10,3,0,0,(byte)172,68},sent.get(3));
        assertArrayEquals(new byte[]{10,0,0,4},sent.get(4));
    }
    @Test public void artworkFragments() throws IOException {
        start();
        add(4,0,17,0,0,2,0,2,0,1,0,0,0,0,0,2,0,1,0,0,0,4,1,2);
        add(4,0,17,0,1,3,4);
        assertArrayEquals(new byte[]{1,2,3,4},new CarLibrary(link).artwork(0,1).pixels);
    }
    @Test public void invalidRecordEndsSession() throws IOException {
        start();
        add(4,0,25,0,0,0,1);
        add(4,0,27,0,0,0,9,65,0);
        assertThrows(IOException.class,()->new CarLibrary(link).page(CarLibrary.Category.TRACK,0,1));
        assertTrue(closed);
    }
    @Test public void lostReplyNeverRetriesSkip() throws IOException {
        start();
        assertThrows(IOException.class,()->new PlayerSession(link).control(Iap.NEXT));
        assertTrue(closed);
        assertEquals(3,sent.size());
    }
    @Test public void badReportFailsClosed() {
        incoming.add(new byte[]{1,1,85,0,0,0,0,0});
        assertThrows(IOException.class,link::identify);
        assertTrue(closed);
    }
}
