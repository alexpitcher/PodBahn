package org.podbahn.app;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.podbahn.app.CarLibrary.Category.*;

public class LibraryStressTest {
    private final SyntheticLibrary device=new SyntheticLibrary();

    private List<String> measured(CarLibrary library,CarLibrary.Category c,int start,int expected) throws IOException {
        device.commands.clear();
        device.generated=0;
        long began=System.nanoTime();
        List<String> page=library.page(c,start,64);
        long micros=(System.nanoTime()-began)/1000;
        // Timing is recorded only. The bounds that pass or fail do not depend on the machine.
        System.out.println("page "+c+" start="+start+" requests="+device.commands.size()
            +" records="+page.size()+" generated="+device.generated+" micros="+micros);
        assertEquals(Arrays.asList(0x18,0x1a),device.commands);
        assertEquals(expected,page.size());
        assertEquals("only the page is built",expected,device.generated);
        return page;
    }

    @Test public void firstMiddleAndFinalPages() throws IOException {
        try (CarLink link=device.connect()) {
            CarLibrary library=new CarLibrary(link);
            assertEquals(SyntheticLibrary.TRACKS,library.count(TRACK));
            assertEquals("Трек 0.0",measured(library,TRACK,0,64).get(0));
            assertEquals("Трек 1250.0",measured(library,TRACK,25000,64).get(0));
            assertEquals("Трек 2499.19",measured(library,TRACK,49984,16).get(15));
        }
    }

    @Test public void recordBoundaries() throws IOException {
        try (CarLink link=device.connect()) {
            CarLibrary library=new CarLibrary(link);
            for (int left : new int[]{1,63,64,65})
                assertEquals(Math.min(left,64),library.page(TRACK,SyntheticLibrary.TRACKS-left,64).size());
            assertTrue(library.page(TRACK,SyntheticLibrary.TRACKS,64).isEmpty());
            assertTrue(library.page(TRACK,Integer.MAX_VALUE,64).isEmpty());
            for (int limit : new int[]{0,65})
                assertThrows(IllegalArgumentException.class,() -> library.page(TRACK,0,limit));
            assertThrows(IllegalArgumentException.class,() -> library.page(TRACK,-1,1));
        }
    }

    @Test public void emptyCategoriesAskOnlyForTheCount() throws IOException {
        try (CarLink link=device.connect()) {
            CarLibrary library=new CarLibrary(link);
            for (CarLibrary.Category c : new CarLibrary.Category[]{PLAYLIST,GENRE,COMPOSER}) {
                device.commands.clear();
                assertTrue(library.page(c,0,64).isEmpty());
                assertEquals(Arrays.asList(0x18),device.commands);
                assertThrows(IllegalArgumentException.class,() -> library.select(c,0));
            }
        }
    }

    @Test public void repeatedAndUnicodeNamesSurvive() throws IOException {
        try (CarLink link=device.connect()) {
            List<String> artists=new CarLibrary(link).page(ARTIST,0,15);
            assertEquals("Various",artists.get(0));
            assertEquals("Various",artists.get(7));
            assertEquals("Ärtist Ω 1 🎵",artists.get(1));
        }
    }

    @Test public void changingCountsAreReadAgainAndARefusalKeepsTheSession() throws IOException {
        try (CarLink link=device.connect()) {
            CarLibrary library=new CarLibrary(link);
            assertEquals(64,library.page(TRACK,1000,64).size());
            device.removedTracks=SyntheticLibrary.TRACKS-10;
            assertEquals(10,library.count(TRACK));
            assertTrue(library.page(TRACK,1000,64).isEmpty());
            device.removedTracks=0;
            device.removeBeforeRetrieve=100;
            assertThrows(CarLink.Refused.class,() -> library.page(TRACK,SyntheticLibrary.TRACKS-64,64));
            assertEquals(CarLink.State.REMOTE,link.state());
            assertEquals(SyntheticLibrary.TRACKS-100,library.count(TRACK));
        }
    }

    @Test public void nestedSelectionNarrowsAndResets() throws IOException {
        try (CarLink link=device.connect()) {
            CarLibrary library=new CarLibrary(link);
            library.select(ARTIST,42);
            assertEquals(SyntheticLibrary.ALBUMS_EACH,library.count(ALBUM));
            assertEquals("Greatest Hits 0 of 42",library.page(ALBUM,0,64).get(0));
            library.select(ALBUM,3);
            List<String> tracks=library.page(TRACK,0,64);
            assertEquals(SyntheticLibrary.TRACKS_EACH,tracks.size());
            assertEquals("Трек 213.0",tracks.get(0));
            assertThrows(IllegalArgumentException.class,() -> library.select(TRACK,SyntheticLibrary.TRACKS_EACH));
            library.reset();
            assertEquals(SyntheticLibrary.TRACKS,library.count(TRACK));
        }
    }

    @Test public void browsingLeavesThePlayQueueAlone() throws IOException {
        try (CarLink link=device.connect()) {
            CarLibrary library=new CarLibrary(link);
            PlayerSession player=new PlayerSession(link);
            PlayerSession.Snapshot before=player.refresh();
            device.commands.clear();
            library.select(ARTIST,499);
            library.select(ALBUM,4);
            library.page(TRACK,0,64);
            // Selection and retrieval only: nothing plays, jumps or controls.
            List<Integer> sent=new ArrayList<>(device.commands);
            sent.removeAll(Arrays.asList(0x17,0x18,0x1a));
            assertTrue(sent.toString(),sent.isEmpty());
            PlayerSession.Snapshot after=player.refresh();
            assertEquals(before.index,after.index);
            assertEquals("Queued 3",after.title);
            assertFalse(device.commands.contains(Iap.JUMP));
        }
    }
}
