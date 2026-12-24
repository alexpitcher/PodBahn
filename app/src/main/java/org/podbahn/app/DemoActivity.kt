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
import org.podbahn.app.ui.LibraryTrack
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
        try {
            state = state.copy(library = session.demoLibrary(100).map {
                LibraryTrack(it.index.toInt(), it.title, it.artist, it.album)
            })
            refresh()
        } catch (_: Exception) {
            state = state.copy(error = "Demo library unavailable")
        }
        setContent {
            PodBahnTheme {
                var lab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                if (lab) {
                    androidx.compose.runtime.DisposableEffect(Unit) {
                        val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                        val oldBehavior = bars.systemBarsBehavior
                        bars.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        bars.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                        onDispose {
                            bars.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                            bars.systemBarsBehavior = oldBehavior
                        }
                    }
                    org.podbahn.app.ui.AluminiumLab { lab = false }
                }
                else PlayerScreen(state, { command(Iap.TOGGLE) }, { command(Iap.PREVIOUS) },
                    { command(Iap.NEXT) }, { index -> perform { session.jump(index.toLong()) } }, { finish() }, openLab = { lab = true })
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
            state = state.copy(title = snapshot.title, artist = snapshot.artist, album = snapshot.album,
                index = snapshot.index.toInt(), durationMs = snapshot.durationMs, elapsedMs = snapshot.elapsedMs,
                playing = snapshot.playing, error = null)
        } catch (_: Exception) {
            state = state.copy(error = "Simulator error")
        }
    }
}
