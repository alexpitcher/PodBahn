package org.podbahn.app

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.podbahn.app.ui.PlayerScreen
import org.podbahn.app.ui.PlayerUiState
import org.podbahn.app.ui.PodBahnTheme

/** Compose presentation backed by the same simulated iAP HID round trip. No audio. */
class DemoActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var session: PlayerSession
    private var state by mutableStateOf(PlayerUiState())
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val device = DemoTransport(SystemClock::elapsedRealtime)
        val hid = HidFraming(HidFraming.Definition(1, 6), HidFraming.Definition(2, 10))
        session = PlayerSession { frame -> hid.decode(hid.encode(device.exchange(hid.decode(hid.encode(frame))))) }
        refresh()
        setContent {
            PodBahnTheme {
                PlayerScreen(state, { command(Iap.TOGGLE) }, { command(Iap.PREVIOUS) },
                    { command(Iap.NEXT) }, { index -> perform { session.jump(index.toLong()) } }, { finish() })
            }
        }
    }

    override fun onResume() { super.onResume(); handler.removeCallbacks(tick); handler.post(tick) }
    override fun onPause() { handler.removeCallbacks(tick); super.onPause() }

    private fun command(control: Int) = perform { session.control(control) }
    private fun perform(action: () -> Unit) {
        try { action(); refresh() } catch (_: Exception) { state = state.copy(error = "Simulator error") }
    }
    private fun refresh() {
        try {
            val snapshot = session.refresh()
            state = PlayerUiState(snapshot.title, snapshot.artist, snapshot.album, snapshot.index.toInt(),
                snapshot.durationMs, snapshot.elapsedMs, snapshot.playing)
        } catch (_: Exception) {
            state = state.copy(error = "Simulator error")
        }
    }
}
