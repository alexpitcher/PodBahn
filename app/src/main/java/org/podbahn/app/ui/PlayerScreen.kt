package org.podbahn.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
    BoxWithConstraints(modifier.fillMaxSize().background(Asphalt).safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
        val wide = maxWidth >= 700.dp && maxWidth > maxHeight
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (wide) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Brand(Modifier.weight(1f))
                    if (openLab != null) TextButton(onClick = openLab, modifier = Modifier.testTag("lab")) { Text("Design lab") }
                    NavTab("Now playing", !browsing, { browsing = false }, "nav-now")
                    NavTab("Library", browsing, { browsing = true }, "nav-library")
                    DiagnosticsButton(onDiagnostics)
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Brand(Modifier.weight(1f))
                    if (openLab != null) TextButton(onClick = openLab, modifier = Modifier.testTag("lab")) { Text("Design lab") }
                    DiagnosticsButton(onDiagnostics)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NavTab("Now playing", !browsing, { browsing = false }, "nav-now", Modifier.weight(1f))
                    NavTab("Library", browsing, { browsing = true }, "nav-library", Modifier.weight(1f))
                }
            }
            if (browsing) {
                LibraryPanel(state, BrowseMode.valueOf(mode), group, listState,
                    { mode = it.name; group = null }, { group = it },
                    { onSelect(it); browsing = false },
                    { browsing = false }, onToggle, Modifier.weight(1f).fillMaxWidth())
            } else if (wide) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Artwork(Modifier.weight(0.9f).fillMaxHeight())
                    Playback(state, onToggle, onPrevious, onNext, Modifier.weight(1.5f).fillMaxHeight())
                }
            } else {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Artwork(Modifier.fillMaxWidth().height(220.dp))
                    Playback(state, onToggle, onPrevious, onNext, Modifier.fillMaxWidth(), scroll = false)
                }
            }
        }
    }
}

@Composable
private fun Brand(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Image(painterResource(R.drawable.ic_podbahn), null, Modifier.size(44.dp))
        Column {
            Text("PodBahn", color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, maxLines = 1)
            // Wraps at large text sizes; "no audio" must not be cut off.
            Text("DEMO · NO AUDIO", color = Muted, fontSize = 11.sp, letterSpacing = 1.sp)
        }
    }
}

@Composable
private fun NavTab(label: String, active: Boolean, onClick: () -> Unit, tag: String, modifier: Modifier = Modifier) {
    Surface(onClick = onClick, modifier = modifier.heightIn(min = 76.dp).testTag(tag),
        color = if (active) Selected else Color.Transparent, shape = RoundedCornerShape(10.dp),
        contentColor = if (active) Amber else Ink) {
        Box(Modifier.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
            Text(label, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, fontSize = 17.sp, maxLines = 1)
        }
    }
}

@Composable
private fun DiagnosticsButton(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, shape = RoundedCornerShape(10.dp),
        modifier = Modifier.heightIn(min = 76.dp).testTag("diagnostics"),
        contentPadding = PaddingValues(horizontal = 12.dp)) {
        Text("USB diagnostics", fontSize = 14.sp)
    }
}

@Composable
private fun Artwork(modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val square = minOf(maxWidth, maxHeight, 350.dp)
        Box(Modifier.size(square).clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(Selected, Panel, Asphalt)))
            .border(1.dp, Amber.copy(alpha = 0.25f), RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center) {
            // Original neutral placeholder; not a real album cover.
            Canvas(Modifier.fillMaxSize()) {
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                for (fraction in listOf(0.30f, 0.38f, 0.46f))
                    drawCircle(Amber.copy(alpha = 0.12f), size.minDimension * fraction, center,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()))
            }
            Image(painterResource(R.drawable.ic_podbahn), "Artwork unavailable", Modifier.size(square * 0.40f).clip(RoundedCornerShape(14.dp)))
        }
    }
}

@Composable
private fun Playback(state: PlayerUiState, onToggle: () -> Unit, onPrevious: () -> Unit, onNext: () -> Unit,
                     modifier: Modifier, scroll: Boolean = true) {
    BoxWithConstraints(modifier) {
        val minHeight = if (scroll) maxHeight else 0.dp
        Column((if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .fillMaxWidth().heightIn(min = minHeight).padding(horizontal = 8.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterVertically)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (state.library.isEmpty()) "NOW PLAYING" else "NOW PLAYING · ${state.index + 1} / ${state.library.size}", color = Amber,
                    fontSize = 13.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp,
                    modifier = Modifier.weight(1f).testTag("track-position"))
                Text(state.error ?: if (state.playing) "PLAYING (SIMULATED)" else "PAUSED",
                    color = if (state.error != null) MaterialTheme.colorScheme.error else Muted,
                    fontSize = 12.sp, modifier = Modifier.testTag("playback-state"))
            }
            Text(state.title, fontSize = 38.sp, lineHeight = 44.sp, fontWeight = FontWeight.SemiBold,
                color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("track-title"))
            Text(state.artist, color = Ink, fontSize = 23.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(state.album, color = Muted, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            val progress = if (state.durationMs > 0) (state.elapsedMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
            Box(Modifier.fillMaxWidth().height(7.dp).progressSemantics(progress).clip(RoundedCornerShape(4.dp)).background(Raised)) {
                Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Amber))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(state.elapsedMs), color = Ink, fontSize = 15.sp)
                Text(formatTime(state.durationMs), color = Muted, fontSize = 15.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MediaControl("Previous", onPrevious, Modifier.weight(1f).testTag("previous"), "previous")
                MediaControl(if (state.playing) "Pause" else "Play", onToggle, Modifier.weight(1.2f).testTag("toggle"),
                    if (state.playing) "pause" else "play", true)
                MediaControl("Next", onNext, Modifier.weight(1f).testTag("next"), "next")
            }
        }
    }
}

@Composable
private fun MediaControl(label: String, action: () -> Unit, modifier: Modifier, symbol: String, primary: Boolean = false) {
    val foreground = if (primary) Asphalt else Ink
    Button(onClick = action, modifier = modifier.heightIn(min = 76.dp), shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (primary) Amber else Panel, contentColor = foreground),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 7.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            MediaGlyph(symbol, foreground, Modifier.size(32.dp))
            Text(label, fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1)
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
                         onNow: () -> Unit, onToggle: () -> Unit, modifier: Modifier) {
    val grouped = remember(state.library, mode) {
        when (mode) {
            BrowseMode.ALBUMS -> state.library.groupBy { it.album }
            BrowseMode.ARTISTS -> state.library.groupBy { it.artist }
            BrowseMode.TRACKS -> emptyMap()
        }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }
    val tracks = if (group != null) grouped[group].orEmpty() else state.library
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BrowseMode.entries.forEach { entry ->
                NavTab(entry.title, entry == mode, { onMode(entry) }, "browse-${entry.name.lowercase(Locale.ROOT)}", Modifier.weight(1f))
            }
        }
        if (group != null) {
            Surface(onClick = { onGroup(null) }, modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp).testTag("browse-back"),
                color = Panel, shape = RoundedCornerShape(10.dp)) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("‹  All ${mode.title.lowercase(Locale.ROOT)}", color = Amber, fontSize = 16.sp)
                    Text(group, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("library-list"), state = listState,
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (state.library.isEmpty()) {
                item { Text(state.error ?: "No tracks available", color = Muted, modifier = Modifier.padding(16.dp)) }
            } else if (mode != BrowseMode.TRACKS && group == null) {
                items(grouped.entries.toList(), key = { it.key }) { item ->
                    LibraryRow(item.key, "${item.value.size} tracks", false, "group-${item.key}", { onGroup(item.key) }, "›")
                }
            } else {
                items(tracks, key = { it.index }) { track ->
                    LibraryRow(track.title, "${track.artist} · ${track.album}", track.index == state.index,
                        "track-${track.index}", { onTrack(track.index) }, if (track.index == state.index) "●" else "›")
                }
            }
        }
        // Playback remains accessible without interrupting library browsing.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(onClick = onNow, modifier = Modifier.weight(1f).heightIn(min = 76.dp).testTag("mini-now"),
                color = Panel, shape = RoundedCornerShape(12.dp)) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(painterResource(R.drawable.ic_podbahn), null, Modifier.size(40.dp))
                    Column(Modifier.weight(1f)) {
                        Text(state.title, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(state.artist, color = Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("›", color = Amber, fontSize = 26.sp)
                }
            }
            Button(onClick = onToggle, modifier = Modifier.size(84.dp, 76.dp).testTag("mini-toggle"),
                shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Asphalt),
                contentPadding = PaddingValues(4.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    MediaGlyph(if (state.playing) "pause" else "play", Asphalt, Modifier.size(30.dp))
                    Text(if (state.playing) "Pause" else "Play", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun LibraryRow(title: String, subtitle: String, selected: Boolean, tag: String, action: () -> Unit, indicator: String) {
    Surface(modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp).clip(RoundedCornerShape(10.dp))
        .clickable(role = Role.Button, onClick = action).testTag(tag), color = if (selected) Selected else Panel) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.width(3.dp).height(42.dp).background(if (selected) Amber else Color.Transparent, RoundedCornerShape(2.dp)))
            Column(Modifier.weight(1f)) {
                Text(title, color = if (selected) Amber else Ink, fontSize = 20.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(indicator, color = if (selected) Amber else Muted, fontSize = 23.sp)
        }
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
