package org.podbahn.app

import android.os.Handler
import android.os.SystemClock
import org.podbahn.app.ui.LibraryQuery
import org.podbahn.app.ui.LibraryRow
import org.podbahn.app.ui.PlayerUiState

/** The optional demo: a simulated device behind the real codecs. No audio, never mixed with live data. */
internal class DemoSession(private val main: Handler, private val publish: ((PlayerUiState) -> PlayerUiState) -> Unit) {
    private val device = DemoTransport(SystemClock::elapsedRealtime)
    private val hid = HidFraming(HidFraming.Definition(1, 6), HidFraming.Definition(2, 10))
    private val session = PlayerSession { frame -> hid.decode(hid.encode(device.exchange(hid.decode(hid.encode(frame))))) }
    private val index = TrackIndex(session.demoLibrary(100).map {
        TrackIndex.Track(it.index.toInt(), it.title, it.artist, it.album)
    })
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            main.postDelayed(this, 500)
        }
    }

    fun begin() { publish { it.copy(queueSize = index.tracksIn(ALL).size, seekable = true) }; tick.run() }
    fun end() = main.removeCallbacks(tick)

    private fun refresh() {
        val now = session.refresh()
        publish {
            it.copy(title = now.title, artist = now.artist, album = now.album, queueIndex = now.index.toInt(),
                durationMs = now.durationMs, elapsedMs = now.elapsedMs, playing = now.playing)
        }
    }
    private fun send(action: () -> Unit) { action(); refresh() }
    fun toggle() = send { session.control(Iap.TOGGLE) }
    fun previous() = send { session.control(Iap.PREVIOUS) }
    fun next() = send { session.control(Iap.NEXT) }
    fun seek(millis: Long) = send { session.seek(millis) }
    fun load(query: LibraryQuery) = publish {
        if (query in it.listings) it else it.copy(listings = it.listings + (query to index.listing(query)))
    }
    fun play(query: LibraryQuery, row: LibraryRow) {
        val track = index.tracksIn(query).getOrNull(row.index) ?: return
        send {
            session.jump(track.index.toLong())
            if (!session.refresh().playing) session.control(Iap.TOGGLE)
        }
    }

    private companion object { val ALL = LibraryQuery(org.podbahn.app.ui.BrowseTab.TRACKS) }
}
