package org.podbahn.app

import org.podbahn.app.ui.BrowseTab
import org.podbahn.app.ui.LibraryQuery
import org.podbahn.app.ui.LibraryRow
import org.podbahn.app.ui.Listing

/** Groups a fully known track list. Device libraries are paged instead; see LiveController. */
internal class TrackIndex(private val tracks: List<Track>) {
    /**
     * albumId is the source's own identity for a record. Without it the album artist separates
     * records that share a title; without either, one title is one record, so that a
     * compilation is never split apart on a guess.
     */
    data class Track(val index: Int, val title: String, val artist: String, val album: String,
                     val albumArtist: String = "", val albumId: String = "")

    private data class Group(val name: String, val subtitle: String, val tracks: List<Track>)

    private fun named(name: String) = name.ifBlank { "Unknown" }

    private val albums: List<Group> by lazy {
        val records = tracks.groupBy { it.albumId.ifEmpty { it.album + "\u0000" + it.albumArtist } }.values.toList()
        val titles = records.groupingBy { it.first().album.lowercase() }.eachCount()
        records.map { record ->
            val first = record.first()
            val count = if (record.size == 1) "1 track" else "${record.size} tracks"
            val owner = first.albumArtist.ifEmpty { record.map { it.artist }.distinct().singleOrNull() ?: "Various artists" }
            // The artist is only worth showing when the title alone is ambiguous.
            val subtitle = if (titles.getValue(first.album.lowercase()) > 1) "$owner · $count" else count
            Group(named(first.album), subtitle, record)
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { group: Group -> group.name }.thenBy { it.subtitle })
    }
    private val artists: List<Group> by lazy {
        tracks.groupBy { it.artist }.map { (name, record) ->
            Group(named(name), if (record.size == 1) "1 track" else "${record.size} tracks", record)
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { group: Group -> group.name })
    }

    private fun groups(tab: BrowseTab) = if (tab == BrowseTab.ALBUMS) albums else artists

    fun tracksIn(query: LibraryQuery): List<Track> =
        if (query.tab == BrowseTab.TRACKS) tracks else groups(query.tab).getOrNull(query.group)?.tracks.orEmpty()

    fun listing(query: LibraryQuery): Listing {
        val rows = if (query.tab != BrowseTab.TRACKS && query.group < 0) {
            groups(query.tab).mapIndexed { i, group ->
                LibraryRow(i, group.name, group.subtitle, group.tracks.first().album, group.tracks.first().artist)
            }
        } else tracksIn(query).mapIndexed { i, track ->
            LibraryRow(i, track.title, "${track.artist} · ${track.album}", track.album, track.artist)
        }
        return Listing(rows.size, rows.associateBy { it.index })
    }
}
