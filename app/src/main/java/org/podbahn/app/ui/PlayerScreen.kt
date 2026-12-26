package org.podbahn.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private enum class Section { NOW, COVERS, LIBRARY }

internal val NavHeight = 76.dp

@Composable
fun PlayerScreen(state: PlayerUiState, actions: PlayerActions, modifier: Modifier = Modifier,
                 initialLibrary: Boolean = false) {
    var section by rememberSaveable { mutableStateOf(if (initialLibrary) Section.LIBRARY else Section.NOW) }
    var tab by rememberSaveable { mutableStateOf(BrowseTab.TRACKS) }
    // The open group within the library, or -1 for the tab's own list.
    var group by rememberSaveable { mutableIntStateOf(-1) }
    var groupName by rememberSaveable { mutableStateOf("") }
    // Each tab keeps its own place while a group is open, so backing out lands where you left.
    val places = listOf(rememberLazyListState(), rememberLazyListState(), rememberLazyListState())
    val flow = remember { FlowPlace() }

    fun closeGroup() { group = -1; groupName = "" }
    // A new connection is a new library.
    LaunchedEffect(state.showsPlayer, state.demo) { if (!state.showsPlayer) { section = Section.NOW; closeGroup() } }
    if (!LocalInspectionMode.current) {
        BackHandler(state.demo && section == Section.NOW) { actions.leaveDemo() }
        BackHandler(state.showsPlayer && section != Section.NOW) {
            if (section == Section.LIBRARY && group >= 0) closeGroup() else section = Section.NOW
        }
    }
    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        val wide = maxWidth >= 700.dp && maxWidth > maxHeight
        Column(Modifier.fillMaxSize()) {
            val caption = when {
                state.demo -> "DEMO · NO AUDIO"
                state.stage == Stage.LIVE && state.sound.isNotEmpty() -> "IPOD · ${state.sound}"
                else -> ""
            }
            val tabs: @Composable (Modifier) -> Unit = { size ->
                AluTab("Now playing", "nav-now", section == Section.NOW, size, NavHeight) { section = Section.NOW }
                AluTab("Cover Flow", "nav-covers", section == Section.COVERS, size, NavHeight) { section = Section.COVERS }
                AluTab("Library", "nav-library", section == Section.LIBRARY, size, NavHeight) { section = Section.LIBRARY }
            }
            Column(Modifier.fillMaxWidth().background(BarMetal).padding(horizontal = 10.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = NavHeight), verticalAlignment = Alignment.CenterVertically) {
                    Brand(caption, Modifier.weight(1f))
                    if (wide && state.showsPlayer) tabs(Modifier)
                    if (state.demo) AluTab("End demo", "end-demo", height = NavHeight) { actions.leaveDemo() }
                    AluTab("Debug", "diagnostics", height = NavHeight) { actions.debug() }
                }
                if (!wide && state.showsPlayer) Row(Modifier.fillMaxWidth()) { tabs(Modifier.weight(1f)) }
            }
            val body = Modifier.weight(1f).fillMaxWidth()
            when {
                !state.showsPlayer -> StatusPanel(state, actions, body)
                section == Section.NOW -> NowPlaying(state, actions, wide, body)
                section == Section.COVERS -> CoverFlow(state, actions, flow, wide, { section = Section.NOW }, body)
                else -> {
                    val query = LibraryQuery(tab, group, groupName)
                    LibraryPanel(state, actions, query, places[tab.ordinal], wide,
                        { tab = it; closeGroup() },
                        { row -> group = row.index; groupName = row.title },
                        { closeGroup() },
                        { section = Section.NOW }, body)
                }
            }
        }
    }
}

/** Everything that is not a player: waiting, asking, connecting or stopped, with the next step. */
@Composable
private fun StatusPanel(state: PlayerUiState, actions: PlayerActions, modifier: Modifier) {
    BoxWithConstraints(modifier.background(BodyMetal)) {
        val height = maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height)
            .padding(horizontal = 32.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
            Text(state.headline, color = Ink, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, style = titleShadow(), modifier = Modifier.testTag("status-headline"))
            Text(state.detail, color = Muted, fontSize = 19.sp, lineHeight = 26.sp, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 640.dp).testTag("status-detail"))
            val button = Modifier.widthIn(min = 280.dp)
            state.choices.forEachIndexed { i, name ->
                AluButton(name, button.testTag("choice-$i")) { actions.choose(i) }
            }
            if (state.remedy == Remedy.STORAGE_SETTINGS)
                AluButton("Open storage settings", button.testTag("storage-settings"), primary = true) { actions.storageSettings() }
            if (state.remedy != Remedy.NONE)
                AluButton("Retry", button.testTag("retry"), primary = state.remedy == Remedy.RETRY) { actions.retry() }
            if (state.stage == Stage.IDLE || state.stage == Stage.UNPLUGGED || state.stage == Stage.BLOCKED)
                AluButton("Try the demo", button.testTag("demo")) { actions.demo() }
        }
    }
}

@Composable
private fun NowPlaying(state: PlayerUiState, actions: PlayerActions, wide: Boolean, modifier: Modifier) {
    Column(modifier) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().background(BodyMetal)) {
            val art: @Composable (Modifier) -> Unit = { size ->
                Sleeve(state.album, state.art ?: state.covers[state.album], state.demo, size.sleeveShadow(), "Album artwork")
            }
            if (wide) {
                val side = minOf(maxWidth * 0.36f, maxHeight - 40.dp)
                Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(30.dp)) {
                    art(Modifier.size(side))
                    Playback(state, actions, Modifier.weight(1f).height(side))
                }
            } else {
                val side = minOf(maxWidth - 80.dp, maxHeight * 0.58f)
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
                    art(Modifier.size(side))
                    Playback(state, actions, Modifier.fillMaxWidth(), scroll = false)
                }
            }
        }
        Box(Modifier.fillMaxWidth().background(BarMetal).padding(horizontal = 24.dp, vertical = 14.dp)) {
            TransportPanel(state.playing, "previous", "toggle", "next",
                { actions.previous() }, { actions.toggle() }, { actions.next() })
        }
    }
}

@Composable
internal fun Brand(caption: String, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.padding(start = 6.dp)) {
        val icon = maxWidth >= 160.dp // On a very narrow header the name matters more.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (icon) PodBahnIcon()
            Column {
                Text("PodBahn", color = Ink, fontWeight = FontWeight.Bold, fontSize = 22.sp, maxLines = 1, style = titleShadow(1f))
                // Wraps at large text sizes; "no audio" must not be cut off.
                if (caption.isNotEmpty())
                    Text(caption, color = Muted, fontSize = 11.sp, lineHeight = 13.sp, letterSpacing = 0.6.sp,
                        modifier = Modifier.testTag("source"))
            }
        }
    }
}

@Composable
private fun Playback(state: PlayerUiState, actions: PlayerActions, modifier: Modifier, scroll: Boolean = true) {
    BoxWithConstraints(modifier) {
        val minHeight = if (scroll) maxHeight else 0.dp
        Column((if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .fillMaxWidth().heightIn(min = minHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val position = when {
                    state.queueIndex < 0 -> "NOW PLAYING"
                    state.queueSize > 0 -> "NOW PLAYING · ${state.queueIndex + 1} / ${state.queueSize}"
                    else -> "NOW PLAYING · TRACK ${state.queueIndex + 1}"
                }
                Text(position, color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f).testTag("track-position"))
                Text(when {
                    !state.playing -> "PAUSED"
                    state.demo -> "PLAYING (SIMULATED)"
                    else -> "PLAYING"
                }, color = Muted, fontSize = 13.sp, modifier = Modifier.testTag("playback-state"))
            }
            val idle = state.queueIndex < 0
            Text(state.artist, color = Muted, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (idle) "Nothing playing" else state.title, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.8).sp,
                fontWeight = FontWeight.Bold, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, style = titleShadow(), modifier = Modifier.testTag("track-title"))
            Text(state.album, color = Muted, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Progress(state, actions)
            val note = state.notice ?: state.detail
            if (note.isNotEmpty())
                Text(note, color = MaterialTheme.colorScheme.error, fontSize = 14.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("notice"))
        }
    }
}

@Composable
private fun Progress(state: PlayerUiState, actions: PlayerActions) {
    val known = state.durationMs > 0
    // Where a finger is holding the knob, before it is let go.
    var held by remember(state.queueIndex, state.title) { mutableStateOf<Float?>(null) }
    val fraction = held ?: if (known) (state.elapsedMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    val shown = held?.let { (it * state.durationMs).toLong() } ?: state.elapsedMs
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (known) formatTime(shown) else "–:––", color = Color.LightGray, modifier = Modifier.testTag("elapsed"))
        Groove(fraction, Modifier.weight(1f).testTag("progress"),
            seek = if (state.seekable && known) SeekGesture({ held = it }) {
                held = null
                actions.seek((it * state.durationMs).toLong())
            } else null)
        Text(if (known) "−" + formatTime((state.durationMs / 1000 - shown / 1000).coerceAtLeast(0) * 1000) else "–:––",
            color = Color.LightGray)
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
private fun LibraryPanel(state: PlayerUiState, actions: PlayerActions, query: LibraryQuery, place: LazyListState,
                         wide: Boolean, onTab: (BrowseTab) -> Unit, onGroup: (LibraryRow) -> Unit, onBack: () -> Unit,
                         onNow: () -> Unit, modifier: Modifier) {
    LaunchedEffect(query, state.demo) { actions.show(query) }
    val listing = state.listings[query] ?: Listing()
    val grouped = query.tab != BrowseTab.TRACKS && query.group < 0
    val category: @Composable (BrowseTab, Modifier) -> Unit = { entry, size ->
        AluTab(entry.title, "browse-${entry.name.lowercase(Locale.ROOT)}", entry == query.tab, size, NavHeight) { onTab(entry) }
    }
    Column(modifier) {
        if (!wide) Row(Modifier.fillMaxWidth().background(BodyMetal).padding(horizontal = 10.dp)) {
            BrowseTab.entries.forEach { category(it, Modifier.weight(1f)) }
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            if (wide) Column(Modifier.width(168.dp).fillMaxHeight().background(BodyMetal)
                .verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp)) {
                BrowseTab.entries.forEach { category(it, Modifier.fillMaxWidth()) }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (query.group >= 0) {
                    Row(Modifier.fillMaxWidth().heightIn(min = NavHeight).background(BarMetal).testTag("browse-back")
                        .clickable(role = Role.Button, onClick = onBack).padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Text("‹  All ${query.tab.title.lowercase(Locale.ROOT)}", color = Muted, fontSize = 17.sp, style = titleShadow(1f))
                        Text(query.groupName, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = titleShadow(1f))
                    }
                }
                val list: @Composable (LazyListState) -> Unit = { position ->
                    LazyColumn(Modifier.weight(1f).fillMaxWidth().background(IndexPaper).testTag("library-list"), state = position) {
                        val empty = listing.error ?: when (listing.count) { -1 -> "Loading…"; 0 -> "Nothing here"; else -> null }
                        if (empty != null) item { Text(empty, color = IndexInk, modifier = Modifier.padding(20.dp)) }
                        else items(listing.count, key = { it }) { i ->
                            val row = listing.rows[i]
                            if (row == null) {
                                LaunchedEffect(query, i) { actions.load(query, i) }
                                Box(Modifier.fillMaxWidth().heightIn(min = 78.dp).background(IndexRow))
                            } else if (grouped) {
                                LibraryRowView(row, row.subtitle, false, "group-${row.title}", "›", state) { onGroup(row) }
                            } else {
                                // Device rows carry no queue position, so the playing row is known by its names.
                                val current = if (state.demo) row.title == state.title && row.album == state.album
                                    else row.title == state.title && (row.album.isEmpty() || row.album == state.album)
                                LibraryRowView(row, row.subtitle.ifEmpty { row.album.ifEmpty { row.artist } }, current,
                                    "track-$i", if (current) "●" else "›", state) {
                                    actions.play(query, row)
                                    onNow()
                                }
                            }
                        }
                    }
                }
                // An opened group starts at the top; the tab's own list keeps its place.
                if (query.group < 0) key(query.tab) { list(place) }
                else key(query) { list(rememberSaveable(saver = LazyListState.Saver) { LazyListState() }) }
            }
        }
        MiniPlayer(state, actions, onNow)
    }
}

/** Playback remains accessible without interrupting browsing. */
@Composable
internal fun MiniPlayer(state: PlayerUiState, actions: PlayerActions, onNow: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(BarMetal)) {
        val fraction = if (state.durationMs > 0) (state.elapsedMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth().height(3.dp).background(Color.Black).progressSemantics(fraction).testTag("mini-progress")) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Color(0xff919497)))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 76.dp).testTag("mini-now").clickable(role = Role.Button, onClick = onNow)
                .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Sleeve(state.album, state.art ?: state.covers[state.album], state.demo, Modifier.size(56.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (state.queueIndex < 0) "Nothing playing" else state.title, color = Ink, fontSize = 18.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = titleShadow(1f))
                    Text(state.artist, color = Muted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            TransportKey("Previous", "mini-previous", Modifier.size(76.dp)) { actions.previous() }
            TransportKey(if (state.playing) "Pause" else "Play", "mini-toggle", Modifier.size(92.dp, 76.dp), true) { actions.toggle() }
            TransportKey("Next", "mini-next", Modifier.size(76.dp)) { actions.next() }
        }
    }
}

@Composable
private fun LibraryRowView(row: LibraryRow, subtitle: String, selected: Boolean, tag: String, indicator: String,
                           state: PlayerUiState, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 78.dp).background(if (selected) SelectedBlue else IndexRow)
        .testTag(tag).clickable(role = Role.Button, onClick = action).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Sleeve(row.album, state.covers[row.album], state.demo, Modifier.size(60.dp))
        Column(Modifier.weight(1f)) {
            Text(row.title, color = if (selected) Color.White else IndexInk, fontSize = 20.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty())
                Text(subtitle, color = if (selected) Color.White else Color.DarkGray, fontSize = 15.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(indicator, color = if (selected) Color.White else IndexInk, fontSize = if (selected) 18.sp else 30.sp)
    }
}

internal fun formatTime(ms: Long) = String.format(Locale.ROOT, "%d:%02d", ms / 60000, (ms / 1000) % 60)

@Composable
private fun PlayerDesignPreview(startLibrary: Boolean = false) {
    val state = PlayerUiState(Stage.DEMO, title = "Northbound", artist = "Signal Archive", album = "Road Sessions",
        queueIndex = 0, queueSize = 5, durationMs = 216000, elapsedMs = 42000, seekable = true,
        listings = mapOf(LibraryQuery(BrowseTab.TRACKS) to Listing(1,
            mapOf(0 to LibraryRow(0, "Northbound", "Signal Archive · Road Sessions", "Road Sessions")))))
    PodBahnTheme { PlayerScreen(state, object : PlayerActions {}, initialLibrary = startLibrary) }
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
