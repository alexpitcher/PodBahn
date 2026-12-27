package org.podbahn.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A head unit changes configuration for day/night and similar. The player must not restart. */
@RunWith(AndroidJUnit4::class)
class PlayerStateTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun await(tag: String, value: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag(tag) and hasText(value)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun trackAndPlaybackSurviveRecreation() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as PodBahnApp
        app.replaceController(null)
        ActivityScenario.launch(PlayerActivity::class.java).use { scenario ->
            compose.onNodeWithTag("demo").performClick()
            await("track-title", "Northbound")
            compose.onNodeWithTag("next").performClick()
            compose.onNodeWithTag("toggle").performClick()
            await("track-title", "After the Rain")
            scenario.recreate()
            await("track-title", "After the Rain")
            await("playback-state", "PLAYING (SIMULATED)")
        }
    }
}
