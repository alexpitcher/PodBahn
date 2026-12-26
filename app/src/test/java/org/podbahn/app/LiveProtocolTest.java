package org.podbahn.app;

import java.io.IOException;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

/** What the live app asks of an iPod, against the scripted one. */
public class LiveProtocolTest {
    private static CarLink connect(ScriptedIpod ipod,int rate) throws IOException {
        CarLink link=new CarLink(ipod,ipod.hid,ipod.hid);
        link.offerSeeking();
        link.identify(rate);
        return link;
    }

    @Test public void seekMovesAndIsReadBack() throws IOException {
        ScriptedIpod ipod=new ScriptedIpod();
        CarLink link=connect(ipod,0);
        assertTrue(link.seekingOffered());
        PlayerSession player=new PlayerSession(link);
        link.exchange(Iap.display(Iap.GET_STATE_INFO,Iap.TRACK_TIME));
        player.seek(123456);
        assertEquals(123456,player.refresh().elapsedMs);
        assertEquals(1,ipod.count("3:14"));
    }
    @Test public void audioRateIsNegotiatedAlongsideSeeking() throws IOException {
        ScriptedIpod ipod=new ScriptedIpod();
        CarLink link=connect(ipod,44100);
        assertEquals(44100,link.effectiveRate());
        assertTrue(link.seekingOffered());
    }
    @Test public void seekUsesTheDisplayRemoteWireFormat() {
        assertArrayEquals(new byte[]{3,14,0,0,1,(byte)0xe2,0x40},Iap.payload(Iap.seek(123456)));
    }
    @Test public void aRefusedSeekKeepsTheSession() throws IOException {
        ScriptedIpod ipod=new ScriptedIpod();
        ipod.refuseSeek=true;
        CarLink link=connect(ipod,0);
        PlayerSession player=new PlayerSession(link);
        assertThrows(CarLink.Refused.class,() -> player.seek(5000));
        assertEquals("Northbound",player.refresh().title);
        assertEquals(1,ipod.count("3:14"));
    }
    @Test public void seekingIsNeverSentUnlessAskedFor() throws IOException {
        ScriptedIpod ipod=new ScriptedIpod();
        CarLink link=new CarLink(ipod,ipod.hid,ipod.hid);
        link.identify(0);
        assertFalse(link.seekingOffered());
        assertThrows(IOException.class,() -> link.exchange(Iap.seek(1)));
        assertEquals(0,ipod.count("3:14"));
    }
    @Test public void aChosenRowPlaysThroughTheDatabaseSelection() throws IOException {
        ScriptedIpod ipod=new ScriptedIpod();
        CarLink link=connect(ipod,0);
        CarLibrary library=new CarLibrary(link);
        library.reset();
        int album=library.page(CarLibrary.Category.ALBUM,0,32).indexOf("Road Sessions");
        library.select(CarLibrary.Category.ALBUM,album);
        assertEquals(Arrays.asList("Northbound","After the Rain","Last Exit"),
            library.page(CarLibrary.Category.TRACK,0,32));
        library.play(2);
        // Row 2 of the album, not queue position 2 of everything.
        assertEquals("Last Exit",new PlayerSession(link).refresh().title);
    }
    @Test public void artworkDecodesAndItsAbsenceIsHarmless() throws IOException {
        ScriptedIpod ipod=new ScriptedIpod();
        CarLink link=connect(ipod,0);
        CarLibrary library=new CarLibrary(link);
        int format=library.formats().get(0);
        ArtworkImage image=ArtworkImage.decode(library.artwork(0,format));
        assertEquals(64,image.width);
        ipod.noArtwork=true;
        assertNull(library.artwork(0,format).pixels);
        assertEquals(CarLink.State.REMOTE,link.state());
    }
}
