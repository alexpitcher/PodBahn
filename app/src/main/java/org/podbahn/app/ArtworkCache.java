package org.podbahn.app;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Least recently used album artwork within a byte budget. Keyed by artist and album,
 * because albums often share a title. Nothing outlives the device session that read it.
 */
final class ArtworkCache {
    private static final class Key {
        private final String artist, album;
        Key(String artist,String album) {
            this.artist=Objects.requireNonNull(artist); this.album=Objects.requireNonNull(album);
        }
        @Override public boolean equals(Object o) {
            return o instanceof Key && ((Key)o).artist.equals(artist) && ((Key)o).album.equals(album);
        }
        @Override public int hashCode() { return Objects.hash(artist,album); }
    }

    private final int budget;
    private final LinkedHashMap<Key,ArtworkImage> entries=new LinkedHashMap<>(16,0.75f,true);
    private int used, session;

    ArtworkCache(int budgetBytes) {
        if (budgetBytes<1) throw new IllegalArgumentException("budget");
        budget=budgetBytes;
    }
    /** Call on connect and disconnect. Returns the token a read for this session must present. */
    synchronized int newSession() {
        entries.clear();
        used=0;
        return ++session;
    }
    /** Refuses a result from an earlier session, and an image larger than the whole budget. */
    synchronized boolean put(int token,String artist,String album,ArtworkImage image) {
        if (token!=session || image.bytes()>budget) return false;
        ArtworkImage old=entries.put(new Key(artist,album),image);
        used+=image.bytes()-(old==null ? 0 : old.bytes());
        for (Iterator<Map.Entry<Key,ArtworkImage>> it=entries.entrySet().iterator();used>budget;) {
            used-=it.next().getValue().bytes();
            it.remove();
        }
        return true;
    }
    synchronized ArtworkImage get(String artist,String album) { return entries.get(new Key(artist,album)); }
    /** Whether only one artist's record of this name has been seen. */
    synchronized boolean unambiguous(String album) {
        int found=0;
        for (Key key:entries.keySet()) if (key.album.equals(album)) found++;
        return found<=1;
    }
    synchronized int usedBytes() { return used; }
}
