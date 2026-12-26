package org.podbahn.app

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import org.podbahn.app.ui.PlayerScreen
import org.podbahn.app.ui.PodBahnTheme
import org.podbahn.app.ui.Stage

/** The app's front door: the player, fed by the live session. */
class PlayerActivity : ComponentActivity() {
    private lateinit var controller: LiveController
    private var asked = false
    private val audio = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        asked = false
        controller.audioPermissionAnswered()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = (application as PodBahnApp).controller
        asked = savedInstanceState?.getBoolean(ASKED) == true
        setContent {
            PodBahnTheme {
                val state = controller.ui
                LaunchedEffect(state.stage) {
                    if (state.stage == Stage.AUDIO_PERMISSION && !asked) {
                        asked = true
                        audio.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
                PlayerScreen(state, controller)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        controller.onDebug = { startActivity(Intent(this, MainActivity::class.java)) }
        controller.onStorageSettings = {
            try { startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }
            catch (_: android.content.ActivityNotFoundException) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        controller.start()
    }

    override fun onPause() {
        controller.onDebug = {}
        controller.onStorageSettings = {}
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        controller.discover()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(ASKED, asked)
    }

    private companion object { const val ASKED = "asked-audio" }
}
