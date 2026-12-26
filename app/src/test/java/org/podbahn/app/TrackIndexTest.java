package org.podbahn.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import org.podbahn.app.ui.BrowseTab;
import org.podbahn.app.ui.LibraryQuery;
import org.podbahn.app.ui.Listing;
import static org.junit.Assert.*;

/** Issue #32: records that share a title, and compilations that do not share an artist. */
public class TrackIndexTest {
    private static TrackIndex.Track track(int i,String artist,String album,String albumArtist) {
        return new TrackIndex.Track(i,"Song "+i,artist,album,albumArtist,"");
    }
    private final TrackIndex index=new TrackIndex(Arrays.asList(
        track(0,"Arden","Greatest Hits","Arden"),
        track(1,"Mae Field","Greatest Hits","Mae Field"),
        track(2,"Arden","Greatest Hits","Arden"),
        track(3,"Relay","Summer Mix",""),
        track(4,"Meridian","Summer Mix","")));

    private static List<Integer> queuePositions(List<TrackIndex.Track> tracks) {
        List<Integer> out=new ArrayList<>();
        for (TrackIndex.Track t:tracks) out.add(t.getIndex());
        return out;
    }
    @Test public void sameTitleIsSeparatedAndCompilationsStayWhole() {
        Listing albums=index.listing(new LibraryQuery(BrowseTab.ALBUMS,-1,""));
        assertEquals(3,albums.getCount());
        assertEquals("Greatest Hits",albums.getRows().get(0).getTitle());
        assertEquals("Arden · 2 tracks",albums.getRows().get(0).getSubtitle());
        assertEquals("Mae Field · 1 track",albums.getRows().get(1).getSubtitle());
        assertEquals("Summer Mix",albums.getRows().get(2).getTitle());
        assertEquals("2 tracks",albums.getRows().get(2).getSubtitle());
    }
    @Test public void drillingDownKeepsOriginalPlaybackPositions() {
        assertEquals(Arrays.asList(0,2),queuePositions(index.tracksIn(new LibraryQuery(BrowseTab.ALBUMS,0,"Greatest Hits"))));
        assertEquals(Arrays.asList(1),queuePositions(index.tracksIn(new LibraryQuery(BrowseTab.ALBUMS,1,"Greatest Hits"))));
        assertEquals(Arrays.asList(3,4),queuePositions(index.tracksIn(new LibraryQuery(BrowseTab.ALBUMS,2,"Summer Mix"))));
    }
}
