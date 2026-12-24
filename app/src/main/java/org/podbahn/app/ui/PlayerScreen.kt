package org.podbahn.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.podbahn.app.DemoTransport
import org.podbahn.app.R
import java.util.Locale

/** UI data only. Real session and iAP implementation live outside this file. */
data class PlayerUiState(
    val title: String = "Connecting…",
    val artist: String = "",
    val album: String = "",
    val index: Int = 0,
    val durationMs: Long = 0,
    val elapsedMs: Long = 0,
    val playing: Boolean = false,
    val library: List<String> = DemoTransport.TITLES.toList(),
    val error: String? = null
)

@Composable
fun PlayerScreen(
    state: PlayerUiState,
    onToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSelect: (Int) -> Unit,
    onDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.fillMaxSize().background(Asphalt).safeDrawingPadding().padding(16.dp)) {
        val landscape = maxWidth > maxHeight
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_podbahn), null, Modifier.size(44.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("PodBahn", color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 25.sp)
                    Text("DEMO · NO AUDIO", color = Amber, fontSize = 11.sp, letterSpacing = 1.sp)
                }
                OutlinedButton(onClick = onDiagnostics, shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("diagnostics")) {
                    Text("USB diagnostics")
                }
            }
            if (landscape) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NowPlaying(state, onToggle, onPrevious, onNext, Modifier.weight(1.55f).fillMaxHeight())
                    LibraryPanel(state, onSelect, Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    NowPlaying(state, onToggle, onPrevious, onNext, Modifier.weight(1.05f).fillMaxWidth())
                    LibraryPanel(state, onSelect, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun NowPlaying(
    state: PlayerUiState, onToggle: () -> Unit, onPrevious: () -> Unit, onNext: () -> Unit,
    modifier: Modifier
) {
    Surface(modifier, shape = RoundedCornerShape(14.dp), color = Panel) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("NOW PLAYING · ${state.index + 1} / ${state.library.size}", color = Amber,
                fontSize = 13.sp, letterSpacing = 1.sp, modifier = Modifier.testTag("track-position"))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                // Intentional placeholder until real iPod artwork is available.
                Box(
                    Modifier.size(96.dp).clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF473728), Asphalt)))
                        .border(1.dp, Color(0xFF6B5036), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(painterResource(R.drawable.ic_podbahn), null, Modifier.size(76.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(state.title, fontSize = 30.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("track-title"))
                    Text(state.artist, color = Muted, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(state.album, color = Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(state.error ?: if (state.playing) "PLAYING (SIMULATED)" else "PAUSED",
                color = if (state.error != null) MaterialTheme.colorScheme.error else Amber,
                fontSize = 13.sp, modifier = Modifier.testTag("playback-state"))
            val progress = if (state.durationMs > 0) (state.elapsedMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)).background(Raised)) {
                Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Amber))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(state.elapsedMs), color = Muted, fontSize = 13.sp)
                Text(formatTime(state.durationMs), color = Muted, fontSize = 13.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Control("Previous", onPrevious, Modifier.weight(1f).testTag("previous"))
                Control(if (state.playing) "Pause" else "Play", onToggle,
                    Modifier.weight(1f).testTag("toggle"), primary = true)
                Control("Next", onNext, Modifier.weight(1f).testTag("next"))
            }
        }
    }
}

@Composable
private fun Control(label: String, action: () -> Unit, modifier: Modifier, primary: Boolean = false) {
    Button(onClick = action, modifier = modifier.heightIn(min = 52.dp), shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (primary) Amber else Raised,
            contentColor = if (primary) Asphalt else Ink),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp)) {
        Text(label, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1)
    }
}

@Composable
private fun LibraryPanel(state: PlayerUiState, onSelect: (Int) -> Unit, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(14.dp), color = Panel) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Demo library", fontWeight = FontWeight.SemiBold, fontSize = 20.sp, modifier = Modifier.weight(1f))
                Text("${state.library.size} tracks", color = Muted, fontSize = 12.sp)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                state.library.forEachIndexed { index, title ->
                    val selected = index == state.index
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(8.dp))
                        .background(if (selected) Selected else Raised)
                        .clickable { onSelect(index) }.testTag("track-$index")
                        .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(String.format(Locale.ROOT, "%02d", index + 1),
                            color = if (selected) Amber else Muted, fontSize = 13.sp, modifier = Modifier.width(35.dp))
                        Text(title, color = if (selected) Amber else Ink, fontSize = 16.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (selected) Text("•", color = Amber, fontSize = 22.sp)
                    }
                }
            }
        }
    }
}

private fun formatTime(ms: Long) = String.format(Locale.ROOT, "%d:%02d", ms / 60000, (ms / 1000) % 60)

// Android Studio: open this file and select Split / Design. Enable Interactive
// mode to try the controls here; the emulator separately exercises real iAP frames.
@Composable
private fun PlayerDesignPreview() {
    var state by remember { mutableStateOf(PlayerUiState("Northbound", "Signal Archive", "Road Sessions",
        durationMs = 216000, elapsedMs = 42000)) }
    fun select(index: Int) {
        val i = (index + state.library.size) % state.library.size
        state = state.copy(index = i, title = state.library[i], elapsedMs = 0)
    }
    PodBahnTheme {
        PlayerScreen(state, { state = state.copy(playing = !state.playing) },
            { select(state.index - 1) }, { select(state.index + 1) }, ::select, {})
    }
}

@Preview(name = "Eonon • 1024 × 600", widthDp = 1024, heightDp = 600, showBackground = true)
@Composable
fun EononPlayerPreview() = PlayerDesignPreview()

@Preview(name = "Portrait", widthDp = 600, heightDp = 1024, showBackground = true)
@Composable
fun PortraitPlayerPreview() = PlayerDesignPreview()
