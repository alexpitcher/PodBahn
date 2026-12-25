package org.podbahn.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.IOException;
import java.util.*;

/** One test per bound or refusal. Removing the guard must make its test fail. */
public class GuardTest {
    private final HidFraming hid=new HidFraming(new HidFraming.Definition(1,32));
    private final Deque<byte[]> incoming=new ArrayDeque<>();
    private final List<byte[]> sent=new ArrayList<>();
    private int releases;
    private final CarLink link=new CarLink(new CarLink.Reports() {
        public void write(byte[] report,int ms) { sent.add(report); }
        public byte[] read(int ms) throws IOException {
            if (incoming.isEmpty()) throw new IOException("silent");
            return incoming.remove();
        }
        public void close() { releases++; }
    },hid,hid);

    private void add(int... payload) { incoming.addAll(hid.encode(Iap.frame(payload))); }
    private void start() throws IOException {
        add(0,16,4,1,9);
        link.identify();
        sent.clear();
    }
    private static byte[] b(int... values) {
        byte[] out=new byte[values.length];
        for (int i=0;i<values.length;i++) out[i]=(byte)values[i];
        return out;
    }
    private interface Action { void run() throws Exception; }
    private static void fails(String reason,Action action) {
        Exception e=assertThrows(Exception.class,action::run);
        assertTrue(e.getMessage(),e.getMessage().contains(reason));
    }

    /** Answers certificate and challenge requests. Not a real credential of any kind. */
    private static final class Provider implements AccessoryAuth {
        boolean answersStatus;
        int closed;
        public int deviceId() { return 1; }
        public byte[] respond(byte[] p,int ms) {
            if (p[1]==20) return Iap.frame(0,21,0);
            if (p[1]==23) return Iap.frame(0,24,0);
            return p[1]==25 && answersStatus ? Iap.frame(0,21,0) : null;
        }
        public void close() { closed++; }
    }
    private Provider authenticate(boolean answersStatus) throws IOException {
        Provider provider=new Provider();
        provider.answersStatus=answersStatus;
        link.configure(provider,false);
        add(0,2,0,19);
        add(0,20);
        add(0,22,0);
        add(0,23);
        add(0,25,0);
        add(0,2,0,5);
        add(0,16,4,1,9);
        link.identify();
        return provider;
    }

    @Test public void completedAuthentication() throws IOException {
        authenticate(false);
        assertTrue(link.authenticated());
        assertEquals(CarLink.State.REMOTE,link.state());
    }
    @Test public void statusBeforeAnySignature() {
        link.configure(new Provider(),false);
        add(0,2,0,19);
        add(0,25,0);
        fails("unsolicited authentication status",link::identify);
        assertFalse(link.authenticated());
    }
    @Test public void rejectedCertificate() {
        link.configure(new Provider(),false);
        add(0,2,0,19);
        add(0,22,4);
        fails("authentication rejected",link::identify);
    }
    @Test public void providerMayNotAnswerTheFinalStatus() {
        fails("invalid provider response",()->authenticate(true));
    }
    @Test public void noSecondAuthenticationInOneSession() throws IOException {
        authenticate(false);
        add(0,20);
        fails("unexpected authentication traffic",()->link.exchange(Iap.command(Iap.STATUS)));
    }

    @Test public void oversizeReport() throws IOException {
        start();
        incoming.add(new byte[2000]);
        fails("bad HID length",()->link.exchange(Iap.command(Iap.STATUS)));
    }
    @Test public void endlessContinuation() throws IOException {
        start();
        for (int i=0;i<300;i++) {
            byte[] r=new byte[32];
            r[0]=1; r[1]=3;
            incoming.add(r);
        }
        fails("oversize HID frame",()->link.exchange(Iap.command(Iap.STATUS)));
    }
    @Test public void buttonsNeedTheBasicProfile() throws IOException {
        start();
        fails("simple remote not selected",()->link.press(CarLink.Key.NEXT));
        assertTrue(sent.isEmpty());
    }
    @Test public void onlyExtendedCommandsPassThroughExchange() throws IOException {
        start();
        fails("expected extended command",()->link.exchange(Iap.mode(false)));
        assertTrue(sent.isEmpty());
    }
    @Test public void transportIsReleasedOnce() throws IOException {
        start();
        link.close();
        link.close();
        assertEquals(1,releases);
    }
    @Test public void unsupportedRateSendsNothing() {
        assertThrows(IllegalArgumentException.class,()->link.identify(8000));
        assertTrue(sent.isEmpty());
    }
    @Test public void audioEventWithoutARequestedRate() throws IOException {
        start();
        add(10,2);
        fails("unexpected audio negotiation",()->link.exchange(Iap.command(Iap.STATUS)));
    }

    @Test public void longHeaderMustNotEncodeAShortLength() {
        byte[] f=b(255,0x55,0,0,3,4,0,28,0);
        for (int i=2;i<f.length-1;i++) f[f.length-1]-=f[i];
        fails("noncanonical",()->Iap.payload(f));
    }
    @Test public void middleFragmentMarkedAsFirst() {
        HidFraming small=new HidFraming(new HidFraming.Definition(1,6));
        List<byte[]> reports=small.encode(Iap.command(Iap.STATUS,1,2,3,4,5));
        assertTrue(reports.size()>2);
        reports.get(1)[1]=2;
        fails("link sequence",()->small.decode(reports));
    }
    @Test public void declaredLengthAboveThePayloadLimit() {
        HidFraming large=new HidFraming(new HidFraming.Definition(1,1024));
        List<byte[]> reports=new ArrayList<>();
        for (int i=0;i<5;i++) {
            byte[] r=new byte[1024];
            r[0]=1;
            r[1]=(byte)((i>0?1:0)|(i<4?2:0));
            reports.add(r);
        }
        reports.get(0)[2]=0x55; reports.get(0)[4]=0x13; reports.get(0)[5]=(byte)0x88;
        fails("long USB packet",()->large.decode(reports));
    }

    private PlayerSession playing(long duration,long elapsed,int state) {
        return new PlayerSession(frame -> {
            int cmd=Iap.u(Iap.payload(frame)[2]);
            if (cmd==Iap.POSITION) return Iap.frame(4,0,31,0,0,0,0);
            if (cmd==Iap.STATUS) return Iap.frame(4,0,29,0,0,0,(int)duration,0,0,0,(int)elapsed,state);
            return Iap.frame(4,0,cmd+1,65,0);
        });
    }
    @Test public void unknownPlaybackState() {
        fails("unknown playback state",()->playing(100,10,3).refresh());
    }
    @Test public void elapsedIsCappedAtDuration() throws IOException {
        assertEquals(100,playing(100,200,1).refresh().elapsedMs);
    }

    @Test public void selectionPastTheEnd() throws IOException {
        start();
        add(4,0,25,0,0,0,1);
        assertThrows(IllegalArgumentException.class,()->new CarLibrary(link).select(CarLibrary.Category.ALBUM,1));
        assertEquals(1,sent.size());
    }
    @Test public void artworkPacketOutOfOrder() throws IOException {
        CarLibrary.Artwork art=new CarLibrary.Artwork();
        art.accept(Iap.frame(4,0,17,0,0,2,0,2,0,1,0,0,0,0,0,2,0,1,0,0,0,4,1,2));
        fails("artwork sequence",()->art.accept(Iap.frame(4,0,17,0,5,3,4)));
    }
    @Test public void artworkAboveTheAllocationCeiling() {
        CarLibrary.Artwork art=new CarLibrary.Artwork();
        fails("artwork size",()->art.accept(
            Iap.frame(4,0,17,0,0,2,8,0,8,0,0,0,0,0,0,0,0,0,0,0,32,0)));
        assertNull(art.pixels);
    }

    @Test public void oversizeConfigurationDescriptorIsNotFetched() {
        UsbHidProbe probe=new UsbHidProbe((t,r,v,i,buffer,ms) -> {
            System.arraycopy(b(9,2,0x88,0x13),0,buffer,0,4);
            return buffer.length;
        });
        assertNull(probe.configuration(0));
    }
    @Test public void twoReportDescriptorsForOneInterface() {
        byte[] config=b(9,2,30,0,1,5,0,128,50, 9,4,7,0,0,3,0,0,0, 12,0x21,0x11,1,0,2,0x22,8,0,0x22,8,0);
        fails("duplicate report descriptor",()->UsbHidProbe.reportLength(config,5,7,0));
    }
    @Test public void reportLargerThanTheLimit() {
        fails("report too large",()->HidReportLayout.parse(b(0x75,8,0x96,0x88,0x13,0x81,2)));
    }
    @Test public void globalStackDepthIsBounded() {
        int[] items=new int[33+33+6];
        Arrays.fill(items,0,33,0xa4);
        Arrays.fill(items,33,66,0xb4);
        System.arraycopy(new int[]{0x75,8,0x95,1,0x81,2},0,items,66,6);
        fails("global push",()->HidReportLayout.parse(b(items)));
    }
    @Test public void endpointZeroIsNotARoute() {
        CarUsbProfile p=new CarUsbProfile();
        p.inspect(1,0,3,0,128,3,64);
        assertFalse(p.describe(1,1).contains("HID-IN"));
    }
}
