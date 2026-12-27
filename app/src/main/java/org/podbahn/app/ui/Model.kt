package org.podbahn.app.ui

import androidx.compose.ui.graphics.ImageBitmap

enum class Stage { IDLE, CHOOSE, PERMISSION, AUDIO_PERMISSION, CONNECTING, BLOCKED, UNPLUGGED, LIVE, DEMO }

/** The one thing a person can do about a blocked connection. */
enum class Remedy { NONE, RETRY, STORAGE_SETTINGS }

enum class BrowseTab(val title: String) { TRACKS("Tracks"), ALBUMS("Albums"), ARTISTS("Artists") }

/** A list in the library: a tab's own rows, or the tracks inside one of its groups. */
data class LibraryQuery(val tab: BrowseTab, val group: Int = -1, val groupName: String = "")

data class LibraryRow(val index: Int, val title: String, val subtitle: String = "", val album: String = "", val artist: String = "")

/** A list that may still be arriving. count is -1 until known. */
data class Listing(val count: Int = -1, val rows: Map<Int, LibraryRow> = emptyMap(), val error: String? = null)

/** Everything the screens draw. Nothing here is invented by the UI. */
data class PlayerUiState(
    val stage: Stage = Stage.IDLE,
    val headline: String = "",
    val detail: String = "",
    val remedy: Remedy = Remedy.NONE,
    val choices: List<String> = emptyList(),
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val queueIndex: Int = -1,
    /** Zero when the source does not say. */
    val queueSize: Int = 0,
    val durationMs: Long = 0,
    val elapsedMs: Long = 0,
    val playing: Boolean = false,
    val seekable: Boolean = false,
    /** Short description of where the sound goes, for the header. */
    val sound: String = "",
    val notice: String? = null,
    val art: ImageBitmap? = null,
    val listings: Map<LibraryQuery, Listing> = emptyMap(),
    /** Artwork read from the device, by album name, where that name is unambiguous. */
    val covers: Map<String, ImageBitmap> = emptyMap()
) {
    val showsPlayer: Boolean get() = stage == Stage.LIVE || stage == Stage.DEMO
    val demo: Boolean get() = stage == Stage.DEMO
}

interface PlayerActions {
    fun toggle() {}
    fun previous() {}
    fun next() {}
    fun seek(millis: Long) {}
    /** The list now on screen. Requests for other lists are dropped. */
    fun show(query: LibraryQuery) {}
    fun load(query: LibraryQuery, position: Int) {}
    fun play(query: LibraryQuery, row: LibraryRow) {}
    fun retry() {}
    fun choose(index: Int) {}
    fun demo() {}
    fun leaveDemo() {}
    fun storageSettings() {}
    fun debug() {}
}
