package org.podbahn.app

import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/** Real Compose window interaction; same screenshot evidence and API/orientation matrix. */
@RunWith(AndroidJUnit4::class)
class PlayerSmokeTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val mode = InstrumentationRegistry.getArguments().getString("orientation", "landscape")

    private fun await(tag: String, value: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag(tag) and hasText(value)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag(tag).assertTextEquals(value).assertIsDisplayed()
    }

    private fun awaitKey(tag: String, action: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag(tag) and hasContentDescription(action)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun tap(tag: String) {
        // Scroll the specific UI panel where needed and inject a genuine touch gesture.
        val node = compose.onNodeWithTag(tag)
        node.assertIsDisplayed().performTouchInput { click() }
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        SystemClock.sleep(250)
        val file = File(inst.targetContext.filesDir, "ui-$mode-$name.png")
        ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand("screencap -p")).use { input ->
            FileOutputStream(file).use { output -> input.copyTo(output) }
        }
        val bitmap = requireNotNull(BitmapFactory.decodeFile(file.absolutePath)) { "Invalid screenshot: $name" }
        bitmap.recycle()
    }

    @Test fun playerNavigationAndPlayback() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val expected = if (mode == "portrait") Configuration.ORIENTATION_PORTRAIT else Configuration.ORIENTATION_LANDSCAPE
                assertEquals("Wrong emulator orientation", expected, activity.resources.configuration.orientation)
            }
            try {
                await("device-status", "Waiting for an iPod")
                screenshot("diagnostics")
                tap("player-preview")
                await("track-position", "NOW PLAYING · 1 / 5")
                compose.onNodeWithText("DEMO · NO AUDIO").assertIsDisplayed()
                await("track-title", "Northbound")
                await("playback-state", "PAUSED")
                screenshot("player-paused")
                if (mode == "landscape") {
                    compose.onNodeWithTag("lab").performTouchInput { longClick() }
                    await("shelf-title", "Road Sessions")
                    SystemClock.sleep(800)
                    screenshot("sleeves")
                    tap("sleeve-3")
                    SystemClock.sleep(500)
                    screenshot("index")
                    tap("song-0")
                    compose.onNodeWithTag("lab-play").assertContentDescriptionEquals("Pause").assertIsDisplayed()
                    // Wait for the compositor to present Deck. Semantics can precede pixels.
                    val prior = File(inst.targetContext.filesDir, "ui-$mode-index.png").readBytes()
                    val deck = File(inst.targetContext.filesDir, "ui-$mode-deck.png")
                    SystemClock.sleep(800)
                    screenshot("deck")
                    check(!prior.contentEquals(deck.readBytes())) { "Stale Index frame in Deck capture" }
                    tap("lab-play")
                    compose.onNodeWithTag("lab-play").assertContentDescriptionEquals("Play").assertIsDisplayed()
                    tap("lab-0")
                    compose.onNodeWithTag("shelf").performTouchInput { swipeLeft() }
                    compose.waitForIdle()
                    compose.onNodeWithTag("shelf-title").assert(!hasText("Road Sessions"))
                    tap("lab-exit")
                }
                tap("toggle")
                await("playback-state", "PLAYING (SIMULATED)")
                awaitKey("toggle", "Pause")
                screenshot("player-playing")
                tap("next")
                await("track-position", "NOW PLAYING · 2 / 5")
                await("track-title", "After the Rain")
                screenshot("next-track")
                tap("previous")
                await("track-position", "NOW PLAYING · 1 / 5")
                tap("nav-library")
                compose.onNodeWithTag("library-list").assertIsDisplayed()
                screenshot("library-tracks")
                tap("browse-albums")
                compose.onNodeWithText("Road Sessions").assertIsDisplayed()
                screenshot("library-albums")
                tap("group-Road Sessions")
                compose.onNodeWithTag("library-list").performScrollToIndex(2)
                compose.onNodeWithTag("track-4").assertIsDisplayed()
                screenshot("library-album-tracks")
                tap("browse-back")
                tap("browse-artists")
                tap("group-Signal Archive")
                compose.onNodeWithTag("library-list").performScrollToIndex(2)
                tap("track-4")
                await("track-position", "NOW PLAYING · 5 / 5")
                await("track-title", "Last Exit")
                screenshot("selected-track")
                tap("nav-library")
                // Resume the previous artist filter; mini player can pause without leaving it.
                compose.onNodeWithTag("browse-back").assertIsDisplayed()
                tap("mini-toggle")
                awaitKey("mini-toggle", "Play")
                tap("mini-now")
                await("playback-state", "PAUSED")
                tap("diagnostics")
                await("device-status", "Waiting for an iPod")
                screenshot("returned")
            } catch (failure: Throwable) {
                runCatching { screenshot("failure") }
                throw failure
            }
        }
    }
}
