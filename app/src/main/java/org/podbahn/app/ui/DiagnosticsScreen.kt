package org.podbahn.app.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class DeviceRow(val title: String, val detail: String, val onClick: Runnable)
data class DiagnosticsState(val status: String = "Waiting for an iPod", val report: String = "",
                            val devices: List<DeviceRow> = emptyList(),
                            val sweepAvailable: Boolean = false, val sweeping: Boolean = false)

/** Small bridge so the existing Java USB permission and report logic stays intact. */
class DiagnosticsController {
    private var model by mutableStateOf(DiagnosticsState())
    fun install(activity: ComponentActivity, onBack: Runnable, onRefresh: Runnable, onShare: Runnable,
                onSweep: Runnable) {
        activity.setContent {
            PodBahnTheme {
                DiagnosticsScreen(model, { onBack.run() }, { onRefresh.run() }, { onShare.run() }, { onSweep.run() })
            }
        }
    }
    @JvmOverloads
    fun update(status: String, report: String, devices: List<DeviceRow>,
               sweepAvailable: Boolean = false, sweeping: Boolean = false) {
        model = DiagnosticsState(status, report, devices.toList(), sweepAvailable, sweeping)
    }
}

@Composable
fun DiagnosticsScreen(state: DiagnosticsState, onBack: () -> Unit, onRefresh: () -> Unit,
                      onShare: () -> Unit, onSweep: () -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        val landscape = maxWidth > maxHeight
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().background(BarMetal).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Brand("DEBUG", Modifier.weight(1f))
                AluTab("‹  Player", "back-to-player", height = 76.dp, action = onBack)
            }
            Column(Modifier.weight(1f).fillMaxWidth().background(BodyMetal).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(state.status, color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, style = titleShadow(),
                    modifier = Modifier.testTag("device-status"))
                if (landscape) {
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        DevicesPanel(state, onRefresh, Modifier.weight(1f).fillMaxHeight())
                        ReportPanel(state, onShare, onSweep, Modifier.weight(1.3f).fillMaxHeight())
                    }
                } else {
                    DevicesPanel(state, onRefresh, Modifier.weight(1f).fillMaxWidth())
                    ReportPanel(state, onShare, onSweep, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

/** A recessed panel with a machined heading. */
@Composable
private fun Well(title: String, paper: Color, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Column(modifier.clip(shape).background(paper).border(1.dp, Color(0xff3a3b3e), shape)) {
        Text(title, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold, style = titleShadow(1f),
            modifier = Modifier.fillMaxWidth().background(BarMetal).padding(horizontal = 16.dp, vertical = 10.dp))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), content = content)
    }
}

@Composable
private fun DevicesPanel(state: DiagnosticsState, onRefresh: () -> Unit, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Well("Devices", IndexPaper, Modifier.weight(1f).fillMaxWidth()) {
            if (state.devices.isEmpty()) Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("No Apple USB device detected.", color = IndexInk, fontWeight = FontWeight.Medium)
                Text("Connect an iPod using a data cable.", color = Color.DarkGray, fontSize = 15.sp)
            }
            state.devices.forEach { device ->
                Row(Modifier.fillMaxWidth().heightIn(min = 76.dp).background(IndexRow)
                    .clickable(role = Role.Button) { device.onClick.run() }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(device.title, color = IndexInk, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        Text(device.detail, color = Color.DarkGray, fontSize = 15.sp)
                    }
                    Text("›", color = IndexInk, fontSize = 30.sp)
                }
            }
        }
        AluButton("Refresh devices", Modifier.fillMaxWidth(), primary = true, action = onRefresh)
    }
}

@Composable
private fun ReportPanel(state: DiagnosticsState, onShare: () -> Unit, onSweep: () -> Unit, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Well("Connection report", Color(0xff0b0c0e), Modifier.weight(1f).fillMaxWidth()) {
            Text(state.report, color = Color.LightGray, fontSize = 13.sp, letterSpacing = 0.sp, fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(16.dp))
        }
        if (!state.sweepAvailable) Text("Connect and authenticate an iPod to run a full endpoint sweep.",
            color = Color.DarkGray, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
        AluButton(if (state.sweeping) "Running sweep…" else "Run full endpoint sweep", Modifier.fillMaxWidth(),
            primary = state.sweepAvailable, action = { if (state.sweepAvailable && !state.sweeping) onSweep() })
        AluButton("Share redacted report", Modifier.fillMaxWidth(), action = onShare)
    }
}

@Preview(name = "Eonon • USB diagnostics", widthDp = 1024, heightDp = 600, showBackground = true)
@Composable
fun DiagnosticsPreview() {
    PodBahnTheme {
        DiagnosticsScreen(DiagnosticsState(report = "PodBahn 0.1.0 — USB diagnostic\nAndroid API: 34\nUSB host: true\n\nNo configuration or interface changes attempted."),
            {}, {}, {}, {})
    }
}

@Preview(name = "Eonon • connected accessory", widthDp = 1024, heightDp = 600, showBackground = true)
@Composable
fun ConnectedDiagnosticsPreview() {
    PodBahnTheme {
        DiagnosticsScreen(DiagnosticsState("1 Apple USB device(s) · iAP capability unknown",
            "Apple USB — example device\nPermission: false",
            listOf(DeviceRow("Apple USB (example)", "Tap to grant USB permission", Runnable {}))), {}, {}, {}, {})
    }
}
