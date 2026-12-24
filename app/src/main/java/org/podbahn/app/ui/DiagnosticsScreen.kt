package org.podbahn.app.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.podbahn.app.R

data class DeviceRow(val title: String, val detail: String, val onClick: Runnable)
data class DiagnosticsState(val status: String = "Waiting for an iPod", val report: String = "",
                            val devices: List<DeviceRow> = emptyList())

/** Small bridge so the existing Java USB permission and report logic stays intact. */
class DiagnosticsController {
    private var model by mutableStateOf(DiagnosticsState())
    fun install(activity: ComponentActivity, onPreview: Runnable, onRefresh: Runnable, onShare: Runnable) {
        activity.setContent {
            PodBahnTheme {
                DiagnosticsScreen(model, { onPreview.run() }, { onRefresh.run() }, { onShare.run() })
            }
        }
    }
    fun update(status: String, report: String, devices: List<DeviceRow>) {
        model = DiagnosticsState(status, report, devices.toList())
    }
}

@Composable
fun DiagnosticsScreen(state: DiagnosticsState, onPreview: () -> Unit, onRefresh: () -> Unit,
                      onShare: () -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize().background(Asphalt).safeDrawingPadding().padding(16.dp)) {
        val landscape = maxWidth > maxHeight
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_podbahn), null, Modifier.size(44.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("PodBahn", fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 25.sp)
                    Text("USB DIAGNOSTICS", color = Amber, fontSize = 11.sp, letterSpacing = 1.sp)
                }
                Button(onClick = onPreview, shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("player-preview")) { Text("Player preview") }
            }
            Text(state.status, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("device-status"))
            if (landscape) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DevicesPanel(state, onRefresh, Modifier.weight(1f).fillMaxHeight())
                    ReportPanel(state, onShare, Modifier.weight(1.3f).fillMaxHeight())
                }
            } else {
                Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    DevicesPanel(state, onRefresh, Modifier.weight(1f).fillMaxWidth())
                    ReportPanel(state, onShare, Modifier.weight(1f).fillMaxWidth())
                }
            }
            Text("USB diagnostics · live playback not enabled", color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun DevicesPanel(state: DiagnosticsState, onRefresh: () -> Unit, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(14.dp), color = Panel) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Devices", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.devices.isEmpty()) {
                    Text("No Apple USB device detected.", color = Ink, fontWeight = FontWeight.Medium)
                    Text("Connect an iPod using a data cable.", color = Muted, fontSize = 14.sp)
                } else {
                    state.devices.forEach { device ->
                        Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(8.dp))
                            .background(Raised).clickable { device.onClick.run() }.padding(12.dp)) {
                            Text(device.title, fontWeight = FontWeight.Medium)
                            Text(device.detail, color = Muted, fontSize = 13.sp)
                        }
                    }
                }
            }
            Button(onClick = onRefresh, shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Refresh devices") }
        }
    }
}

@Composable
private fun ReportPanel(state: DiagnosticsState, onShare: () -> Unit, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(14.dp), color = Panel) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Connection report", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text(state.report, color = Muted, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
            }
            OutlinedButton(onClick = onShare, shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Share redacted report") }
        }
    }
}

@Preview(name = "Eonon • USB diagnostics", widthDp = 1024, heightDp = 600, showBackground = true)
@Composable
fun DiagnosticsPreview() {
    PodBahnTheme {
        DiagnosticsScreen(DiagnosticsState(report = "PodBahn 0.1.0 — USB diagnostic\nAndroid API: 34\nUSB host: true\n\nNo configuration or interface changes attempted."),
            {}, {}, {})
    }
}

@Preview(name = "Eonon • connected accessory", widthDp = 1024, heightDp = 600, showBackground = true)
@Composable
fun ConnectedDiagnosticsPreview() {
    PodBahnTheme {
        DiagnosticsScreen(DiagnosticsState("1 Apple USB device(s) · iAP capability unknown",
            "Apple USB — example device\nPermission: false",
            listOf(DeviceRow("Apple USB (example)", "Tap to grant USB permission", Runnable {}))), {}, {}, {})
    }
}
