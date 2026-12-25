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
        assertArrayEquals(new byte[]{0,5},sent.get(1));
        assertArrayEquals(new byte[]{0,15,4},sent.get(3));
        assertArrayEquals(new byte[]{10,3,0,0,(byte)172,68},sent.get(2));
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

    @Test public void longFramesAcrossReportSizes() {
        for (int length : new int[]{256,257,511,1024,4096}) {
            byte[] f=new byte[length+6];
            f[0]=-1; f[1]=85; f[3]=(byte)(length>>>8); f[4]=(byte)length;
            for (int i=5;i<f.length-1;i++) f[i]=(byte)i;
            for (int i=2;i<f.length-1;i++) f[f.length-1]-=f[i];
            for (int size : new int[]{4,8,32,64,512,1024}) {
                HidFraming h=new HidFraming(new HidFraming.Definition(1,size));
                assertArrayEquals(f,h.decode(h.encode(f)));
            }
            f[8]^=1;
            assertThrows(IllegalArgumentException.class,()->Iap.payload(f));
        }
    }
    @Test public void reconnectReadsStateWithoutChangingIt() throws IOException {
        for (int cycle=0;cycle<32;cycle++) {
            DemoTransport device=new DemoTransport(()->0L);
            Deque<byte[]> queue=new ArrayDeque<>();
            try (CarLink fresh=new CarLink(new CarLink.Reports(){
                public void write(byte[] r,int ms) throws IOException {
                    byte[] f=output.decode(Collections.singletonList(r));
                    byte[] p=Iap.payload(f);
                    if (p[0]==0 && p[1]==1) return;
                    if (p[0]==4) assertNotEquals(Iap.CONTROL,Iap.u(p[2]));
                    queue.addAll(input.encode(p[0]==0?Iap.frame(0,16,4,1,9):device.exchange(f)));
                }
                public byte[] read(int ms){return queue.remove();}
                public void close(){queue.clear();}
            },input,output)) {
                fresh.identify();
                PlayerSession.Snapshot s=new PlayerSession(fresh).refresh();
                assertFalse(s.playing);
                assertEquals("Northbound",s.title);
                assertEquals(42000,s.elapsedMs);
            }
        }
    }

    @Test public void wrongRateEndsSessionBeforeCapture() throws IOException {
        add(0,2,0,19);
        add(0,2,0,5);
        add(10,4,0,0,187,128);
        assertThrows(IOException.class,()->link.identify(44100));
        assertTrue(closed);
        assertEquals(0,link.rate());
    }
    @Test public void oversizedArtworkIsRejectedBeforeAllocation() {
        CarLibrary.Artwork art=new CarLibrary.Artwork();
        byte[] descriptor=Iap.frame(4,0,17,0,0,2,0,2,0,1,0,0,0,0,0,2,0,1,255,255,255,255);
        assertThrows(IOException.class,()->art.accept(descriptor));
        assertNull(art.pixels);
    }
    @Test public void invalidPageDoesNotTouchDevice() {
        CarLibrary db=new CarLibrary(link);
        assertThrows(IllegalArgumentException.class,()->db.page(CarLibrary.Category.ARTIST,-1,2));
        assertThrows(IllegalArgumentException.class,()->db.page(CarLibrary.Category.TRACK,0,65));
        assertTrue(sent.isEmpty());
    }

    @Test public void simplePressReleaseAndDisplayPower() throws IOException {
        add(0,2,0,19);
        add(0,16,2,1,0);
        link.identifyBasic();
        link.press(CarLink.Key.NEXT);
        assertArrayEquals(new byte[]{2,0,8},sent.get(2));
        assertArrayEquals(new byte[]{2,0,0},sent.get(3));
        add(3,27,1,80);
        assertEquals(336,link.powerStatus());
        assertThrows(IOException.class,()->link.exchange(Iap.command(Iap.STATUS)));
    }
    @Test public void fallbackThenRateChange() throws IOException {
        link.configure(null,true);
        add(0,2,0,19);
        add(10,2);
        add(0,2,0,5);
        add(0,16,4,1,9);
        link.identify(44100);
        assertEquals(0,link.rate());
        assertEquals(44100,link.effectiveRate());
        add(10,4,0,0,187,128);
        add(4,0,31,0,0,0,0);
        link.exchange(Iap.command(Iap.POSITION));
        assertEquals(48000,link.effectiveRate());
        add(10,4,0,0,172,68);
        add(4,0,31,0,0,0,1);
        link.exchange(Iap.command(Iap.POSITION));
        assertEquals(44100,link.effectiveRate());
    }
    @Test public void providerFailureClosesProviderAndLink() {
        boolean[] released={false};
        link.configure(new AccessoryAuth() {
            public int deviceId(){return 1;}
            public byte[] respond(byte[] p,int ms) throws IOException {
                assertTrue(ms>0);
                throw new IOException("hardware absent");
            }
            public void close(){released[0]=true;}
        },false);
        add(0,2,0,19);
        add(0,20);
        assertThrows(IOException.class,()->link.identify(44100));
        assertFalse(link.authenticated());
        assertTrue(closed && released[0]);
        assertEquals(1,sent.size());
    }
    @Test public void unsolicitedAuthSuccessRejected() {
        add(0,25,0);
        assertThrows(IOException.class,link::identify);
        assertFalse(link.authenticated());
    }
    @Test public void diskWarmupDisconnectDoesNotRetry() throws IOException {
        List<String> events=new ArrayList<>();
        BootSequence.Port port=new BootSequence.Port(){
            public void switchAfterEject(){events.add("switch");}
            public CarLink open(){
                events.add("open");
                if (closed) throw new IllegalStateException("disconnected");
                return link;
            }
            public void settle(long ms){events.add("wait "+ms);}
        };
        assertThrows(IOException.class,()->new BootSequence().connect(port,true,false,true));
        assertTrue(events.isEmpty());
        add(0,2,0,19);
        add(0,16,2,1,0);
        BootSequence boot=new BootSequence();
        assertThrows(IllegalStateException.class,()->boot.connect(port,true,true,true));
        assertEquals(BootSequence.Stage.FAILED,boot.stage);
        assertTrue(closed);
        assertEquals(Arrays.asList("switch","open","wait 25000","open"),events);
        assertThrows(IOException.class,()->boot.connect(port,true,true,true));
    }
}
