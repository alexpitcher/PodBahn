package org.podbahn.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.podbahn.app.R
import java.util.Locale

data class LibraryTrack(val index: Int, val title: String, val artist: String, val album: String)

/** UI data only; real session and iAP implementation live outside this file. */
data class PlayerUiState(
    val title: String = "Connecting…",
    val artist: String = "",
    val album: String = "",
    val index: Int = 0,
    val durationMs: Long = 0,
    val elapsedMs: Long = 0,
    val playing: Boolean = false,
    val library: List<LibraryTrack> = emptyList(),
    val error: String? = null
)

private enum class BrowseMode(val title: String) { TRACKS("Tracks"), ALBUMS("Albums"), ARTISTS("Artists") }

@Composable
fun PlayerScreen(
    state: PlayerUiState,
    onToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSelect: (Int) -> Unit,
    onDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
    initialLibrary: Boolean = false,
    openLab: (() -> Unit)? = null
) {
    var browsing by rememberSaveable { mutableStateOf(initialLibrary) }
    var mode by rememberSaveable { mutableStateOf(BrowseMode.TRACKS.name) }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(mode, group) { listState.scrollToItem(0) }
    if (!LocalInspectionMode.current) {
        BackHandler(browsing) {
            if (group != null) group = null else browsing = false
        }
    }
    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        val wide = maxWidth >= 700.dp && maxWidth > maxHeight
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().background(BarMetal).padding(horizontal = 10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Brand("DEMO · NO AUDIO", Modifier.weight(1f).then(if (openLab == null) Modifier else Modifier
                        .testTag("lab")
                        .semantics { onLongClick("Open design lab") { openLab(); true } }
                        .pointerInput(openLab) { detectTapGestures(onLongPress = { openLab() }) }))
                    if (wide) {
                        AluTab("Now playing", "nav-now", !browsing, height = NavHeight) { browsing = false }
                        AluTab("Library", "nav-library", browsing, height = NavHeight) { browsing = true }
                    }
                    AluTab("USB", "diagnostics", height = NavHeight, action = onDiagnostics)
                }
                if (!wide) Row(Modifier.fillMaxWidth()) {
                    AluTab("Now playing", "nav-now", !browsing, Modifier.weight(1f), NavHeight) { browsing = false }
                    AluTab("Library", "nav-library", browsing, Modifier.weight(1f), NavHeight) { browsing = true }
                }
            }
            if (browsing) {
                LibraryPanel(state, BrowseMode.valueOf(mode), group, listState,
                    { mode = it.name; group = null }, { group = it },
                    { onSelect(it); browsing = false },
                    { browsing = false }, onToggle, onPrevious, onNext, wide, Modifier.weight(1f).fillMaxWidth())
            } else {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().background(BodyMetal)) {
                    if (wide) {
                        val side = minOf(maxWidth * 0.36f, maxHeight - 40.dp)
                        Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(30.dp)) {
                            AlbumArt(state.album, Modifier.size(side).sleeveShadow(), "Sample sleeve")
                            Playback(state, Modifier.weight(1f).height(side))
                        }
                    } else {
                        val side = minOf(maxWidth - 80.dp, maxHeight * 0.62f)
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
                            AlbumArt(state.album, Modifier.size(side).sleeveShadow(), "Sample sleeve")
                            Playback(state, Modifier.fillMaxWidth(), scroll = false)
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().background(BarMetal).padding(horizontal = 24.dp, vertical = 14.dp)) {
                    TransportPanel(state.playing, "previous", "toggle", "next", onPrevious, onToggle, onNext)
                }
            }
        }
    }
}

private val NavHeight = 76.dp

@Composable
internal fun Brand(caption: String, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.padding(start = 6.dp)) {
        val icon = maxWidth >= 160.dp // On a very narrow header the name matters more.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (icon) Image(painterResource(R.drawable.ic_podbahn), null, Modifier.size(44.dp))
            Column {
                Text("PodBahn", color = Ink, fontWeight = FontWeight.Bold, fontSize = 22.sp, maxLines = 1, style = titleShadow(1f))
                // Wraps at large text sizes; "no audio" must not be cut off.
                Text(caption, color = Muted, fontSize = 11.sp, lineHeight = 13.sp, letterSpacing = 0.6.sp)
            }
        }
    }
}

@Composable
private fun Playback(state: PlayerUiState, modifier: Modifier, scroll: Boolean = true) {
    BoxWithConstraints(modifier) {
        val minHeight = if (scroll) maxHeight else 0.dp
        Column((if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .fillMaxWidth().heightIn(min = minHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (state.library.isEmpty()) "NOW PLAYING" else "NOW PLAYING · ${state.index + 1} / ${state.library.size}",
                    color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f).testTag("track-position"))
                Text(state.error ?: if (state.playing) "PLAYING (SIMULATED)" else "PAUSED",
                    color = if (state.error != null) MaterialTheme.colorScheme.error else Muted,
                    fontSize = 13.sp, modifier = Modifier.testTag("playback-state"))
            }
            Text(state.artist, color = Muted, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(state.title, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.8).sp, fontWeight = FontWeight.Bold,
                color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                style = titleShadow(), modifier = Modifier.testTag("track-title"))
            Text(state.album, color = Muted, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val progress = if (state.durationMs > 0) (state.elapsedMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
            Row(Modifier.fillMaxWidth().padding(top = 24.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(formatTime(state.elapsedMs), color = Color.LightGray)
                Groove(progress, Modifier.weight(1f).progressSemantics(progress))
                Text("−" + formatTime((state.durationMs / 1000 - state.elapsedMs / 1000).coerceAtLeast(0) * 1000), color = Color.LightGray)
            }
        }
    }
}

/** Familiar transport symbols, drawn as original simple geometric shapes. Labels supply accessibility. */
@Composable
internal fun MediaGlyph(symbol: String, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w=size.width; val h=size.height
        fun triangle(a: Float, b: Float, c: Float) {
            val path=Path().apply { moveTo(w*a,h*0.18f); lineTo(w*b,h*0.5f); lineTo(w*c,h*0.82f); close() }
            drawPath(path,color)
        }
        fun bar(x:Float,width:Float) {
            drawRoundRect(color,Offset(w*x,h*0.18f),Size(w*width,h*0.64f),CornerRadius(w*0.025f))
        }
        when(symbol) {
            "pause" -> { bar(0.24f,0.17f); bar(0.59f,0.17f) }
            "previous" -> { bar(0.12f,0.10f); triangle(0.82f,0.28f,0.82f) }
            "next" -> { triangle(0.18f,0.72f,0.18f); bar(0.78f,0.10f) }
            else -> triangle(0.27f,0.80f,0.27f)
        }
    }
}

@Composable
private fun LibraryPanel(state: PlayerUiState, mode: BrowseMode, group: String?, listState: LazyListState,
                         onMode: (BrowseMode) -> Unit, onGroup: (String?) -> Unit, onTrack: (Int) -> Unit,
                         onNow: () -> Unit, onToggle: () -> Unit,
                         onPrevious: () -> Unit, onNext: () -> Unit, wide: Boolean, modifier: Modifier) {
    val grouped = remember(state.library, mode) {
        when (mode) {
            BrowseMode.ALBUMS -> state.library.groupBy { it.album }
            BrowseMode.ARTISTS -> state.library.groupBy { it.artist }
            BrowseMode.TRACKS -> emptyMap()
        }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }
    val tracks = if (group != null) grouped[group].orEmpty() else state.library
    val category: @Composable (BrowseMode, Modifier) -> Unit = { entry, size ->
        AluTab(entry.title, "browse-${entry.name.lowercase(Locale.ROOT)}", entry == mode, size, NavHeight) { onMode(entry) }
    }
    Column(modifier) {
        if (!wide) Row(Modifier.fillMaxWidth().background(BodyMetal).padding(horizontal = 10.dp)) {
            BrowseMode.entries.forEach { category(it, Modifier.weight(1f)) }
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
        if (wide) Column(Modifier.width(168.dp).fillMaxHeight().background(BodyMetal)
            .verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp)) {
            BrowseMode.entries.forEach { category(it, Modifier.fillMaxWidth()) }
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
        if (group != null) {
            Row(Modifier.fillMaxWidth().heightIn(min = NavHeight).background(BarMetal).testTag("browse-back")
                .clickable(role = Role.Button) { onGroup(null) }.padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Text("‹  All ${mode.title.lowercase(Locale.ROOT)}", color = Muted, fontSize = 17.sp, style = titleShadow(1f))
                Text(group, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = titleShadow(1f))
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().background(IndexPaper).testTag("library-list"), state = listState) {
            if (state.library.isEmpty()) {
                item { Text(state.error ?: "No tracks available", color = IndexInk, modifier = Modifier.padding(20.dp)) }
            } else if (mode != BrowseMode.TRACKS && group == null) {
                items(grouped.entries.toList(), key = { it.key }) { item ->
                    val count = item.value.size
                    LibraryRow(item.key, if (count == 1) "1 track" else "$count tracks", item.value.first().album, false,
                        "group-${item.key}", { onGroup(item.key) }, "›")
                }
            } else {
                items(tracks, key = { it.index }) { track ->
                    LibraryRow(track.title, "${track.artist} · ${track.album}", track.album, track.index == state.index,
                        "track-${track.index}", { onTrack(track.index) }, if (track.index == state.index) "●" else "›")
                }
            }
        }
        }
        }
        // Playback remains accessible without interrupting library browsing.
        Row(Modifier.fillMaxWidth().background(BarMetal), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 76.dp).testTag("mini-now").clickable(role = Role.Button, onClick = onNow)
                .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AlbumArt(state.album, Modifier.size(56.dp))
                Column(Modifier.weight(1f)) {
                    Text(state.title, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = titleShadow(1f))
                    Text(state.artist, color = Muted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            TransportKey("Previous", "mini-previous", Modifier.size(76.dp), action = onPrevious)
            TransportKey(if (state.playing) "Pause" else "Play", "mini-toggle", Modifier.size(92.dp, 76.dp), true, onToggle)
            TransportKey("Next", "mini-next", Modifier.size(76.dp), action = onNext)
        }
    }
}

@Composable
private fun LibraryRow(title: String, subtitle: String, album: String, selected: Boolean, tag: String, action: () -> Unit, indicator: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 78.dp).background(if (selected) SelectedBlue else IndexRow)
        .testTag(tag).clickable(role = Role.Button, onClick = action).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        AlbumArt(album, Modifier.size(60.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (selected) Color.White else IndexInk, fontSize = 20.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = if (selected) Color.White else Color.DarkGray, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(indicator, color = if (selected) Color.White else IndexInk, fontSize = if (selected) 18.sp else 30.sp)
    }
}

private fun formatTime(ms: Long) = String.format(Locale.ROOT, "%d:%02d", ms / 60000, (ms / 1000) % 60)

// Standalone synthetic design data; the actual emulator demo gets its library through PlayerSession.
@Composable
private fun PlayerDesignPreview(startLibrary: Boolean = false) {
    val sample = listOf(LibraryTrack(0,"Northbound","Signal Archive","Road Sessions"),
        LibraryTrack(1,"After the Rain","Signal Archive","Road Sessions"),
        LibraryTrack(2,"Midnight Junction","Night Transit","Night Service"),
        LibraryTrack(3,"Autobahn Lights","Night Transit","Night Service"),
        LibraryTrack(4,"Last Exit","Signal Archive","Road Sessions"))
    var state by remember { mutableStateOf(PlayerUiState("Northbound", "Signal Archive", "Road Sessions",
        durationMs = 216000, elapsedMs = 42000, library = sample)) }
    fun select(index: Int) {
        val i = (index + sample.size) % sample.size
        val track = sample[i]
        state = state.copy(index = i, title = track.title, artist = track.artist, album = track.album, elapsedMs = 0)
    }
    PodBahnTheme {
        PlayerScreen(state, { state = state.copy(playing = !state.playing) },
            { select(state.index - 1) }, { select(state.index + 1) }, ::select, {}, initialLibrary = startLibrary)
    }
}

@Preview(name = "Eonon • 1024 × 600", widthDp = 1024, heightDp = 600, showBackground = true)
@Composable
fun EononPlayerPreview() = PlayerDesignPreview()

@Preview(name = "Portrait", widthDp = 600, heightDp = 1024, showBackground = true)
@Composable
fun PortraitPlayerPreview() = PlayerDesignPreview()

@Preview(name = "Eonon • Library", widthDp = 1024, heightDp = 600, showBackground = true)
@Composable
fun EononLibraryPreview() = PlayerDesignPreview(startLibrary = true)
