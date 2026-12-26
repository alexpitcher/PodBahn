package org.podbahn.app

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch

/**
 * The launcher and controller that ship, with nothing replaced above the hardware boundary.
 * Nothing here says anything about a physical iPod.
 */
@RunWith(AndroidJUnit4::class)
class LiveFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext.applicationContext as PodBahnApp
    private val mode = InstrumentationRegistry.getArguments().getString("orientation", "landscape")
    private val hw = ScriptedHardware()
    private val original = PodBahnApp.hardware
    private lateinit var scenario: ActivityScenario<PlayerActivity>

    @Before fun launch() {
        PodBahnApp.hardware = { hw }
        inst.runOnMainSync { app.replaceController(null) }
        scenario = ActivityScenario.launch(PlayerActivity::class.java)
    }

    @After fun close() {
        inst.runOnMainSync { hw.unplug() }
        inst.waitForIdleSync()
        scenario.close()
        PodBahnApp.hardware = original
        inst.runOnMainSync { app.replaceController(null) }
    }

    private fun until(what: String, condition: () -> Boolean) {
        try { compose.waitUntil(15_000) { condition() } }
        catch (e: Throwable) {
            runCatching { screenshot("failure", settle = false) }
            throw AssertionError("Never happened: $what\n${app.health.report()}", e)
        }
    }
    private fun exists(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    private fun await(tag: String, text: String) = until("$tag = $text") { exists(hasTestTag(tag) and hasText(text)) }
    private fun awaitTag(tag: String) = until(tag) { exists(hasTestTag(tag)) }
    private fun tap(tag: String) { awaitTag(tag); compose.onNodeWithTag(tag).performTouchInput { click() } }

    private fun screenshot(name: String, settle: Boolean = true) {
        // A failure may be exactly that the screen never settles, so do not wait for it then.
        if (settle) compose.waitForIdle()
        SystemClock.sleep(300)
        val file = File(inst.targetContext.filesDir, "ui-$mode-live-$name.png")
        ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand("screencap -p")).use { input ->
            FileOutputStream(file).use { output -> input.copyTo(output) }
        }
        requireNotNull(BitmapFactory.decodeFile(file.absolutePath)) { "Invalid screenshot: $name" }.recycle()
    }

    private fun awaitSeekable() = until("seek knob") {
        exists(hasTestTag("progress") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
    }

    /** Attach and grant, ending on the live player. */
    private fun connect() {
        hw.plug()
        await("track-title", "Northbound")
        await("source", "IPOD · USB AUDIO")
    }

    @Test fun refusalRetryThenRealTrackWithoutStartingPlayback() {
        await("status-headline", "Connect your iPod")
        screenshot("idle")
        hw.grantOnRequest = false
        hw.plug()
        await("status-headline", "USB access was not allowed")
        // A repeated attach must not ask again by itself.
        hw.poke()
        SystemClock.sleep(500)
        assertEquals(1, hw.requests)
        screenshot("blocked")

        hw.grantOnRequest = true
        hw.hold = CountDownLatch(1)
        tap("retry")
        await("status-headline", "Connecting")
        screenshot("connecting")
        hw.hold?.countDown()
        await("track-title", "Northbound")
        await("playback-state", "PAUSED")
        assertEquals("attaching must not press anything", 0, hw.ipod.count("4:${Iap.CONTROL}"))
        assertFalse(compose.onAllNodesWithText("DEMO", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun controlsSoundAndSeekingReachTheDevice() {
        connect()
        tap("toggle")
        await("playback-state", "PLAYING")
        assertTrue(hw.ipod.isPlaying)
        until("sound delivered") { hw.framesOut > 1000 }
        assertEquals("unity gain: the system volume decides", 1000, hw.loudest)
        screenshot("playing")

        awaitSeekable()
        compose.onNodeWithTag("progress").performTouchInput { click(percentOffset(0.75f, 0.5f)) }
        until("seek") { hw.ipod.elapsed() in 150_000..175_000 }
        compose.onNodeWithTag("progress").performSemanticsAction(SemanticsActions.SetProgress) { it(0.1f) }
        until("seek back") { hw.ipod.elapsed() in 18_000..30_000 }

        tap("next")
        await("track-title", "After the Rain")
        tap("previous")
        await("track-title", "Northbound")
        tap("toggle")
        await("playback-state", "PAUSED")
        assertFalse(hw.ipod.isPlaying)
    }

    @Test fun aRefusedSeekTurnsSeekingOffAndKeepsPlaying() {
        hw.ipod.refuseSeek = true
        connect()
        awaitSeekable()
        compose.onNodeWithTag("progress").performTouchInput { click(percentOffset(0.75f, 0.5f)) }
        await("notice", "This iPod does not allow seeking.")
        compose.onNodeWithTag("progress").assert(SemanticsMatcher.keyNotDefined(SemanticsActions.SetProgress))
        assertEquals(1, hw.ipod.count("3:14"))
        tap("next")
        await("track-title", "After the Rain")
    }

    @Test fun libraryPlaysTheChosenRowAndKeepsItsPlace() {
        // Enough albums to scroll and to need several pages.
        for (i in 0 until 200) hw.ipod.songs.add(ScriptedIpod.Song("Track $i", "Band $i", "Zz %03d".format(i)))
        connect()
        tap("nav-library")
        awaitTag("track-0")
        screenshot("library")
        tap("browse-albums")
        awaitTag("group-Glasshouse")
        compose.onNodeWithTag("library-list").performScrollToIndex(150)
        until("late page") { exists(hasTestTag("group-Zz 143")) }
        compose.onNodeWithTag("group-Zz 143").performClick()
        awaitTag("track-0")
        tap("browse-back")
        compose.onNodeWithTag("group-Zz 143").assertIsDisplayed()
        // The system back gesture returns to the same place as the button.
        compose.onNodeWithTag("group-Zz 143").performClick()
        awaitTag("track-0")
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        awaitTag("group-Zz 143")
        compose.onNodeWithTag("group-Zz 143").assertIsDisplayed()

        compose.onNodeWithTag("library-list").performScrollToIndex(0)
        awaitTag("group-Night Service")
        compose.onNodeWithTag("group-Night Service").performClick()
        until("tracks of the album") { exists(hasText("Autobahn Lights")) }
        compose.onNodeWithText("Autobahn Lights").performClick()
        await("track-title", "Autobahn Lights")
        await("playback-state", "PLAYING")
        assertEquals("Autobahn Lights", hw.ipod.nowPlaying())
    }

    @Test fun coverFlowBrowsingLeavesPlaybackAlone() {
        connect()
        tap("toggle")
        await("playback-state", "PLAYING")
        tap("nav-covers")
        await("shelf-title", "Road Sessions")
        SystemClock.sleep(800)
        screenshot("coverflow")
        compose.onNodeWithTag("shelf").performTouchInput { swipeLeft() }
        until("moved on") { !exists(hasTestTag("shelf-title") and hasText("Road Sessions")) }
        compose.onNodeWithTag("shelf").performTouchInput { click(center) }
        awaitTag("flow-tracks")
        if (mode == "landscape") {
            tap("index-0")
            until("another album's tracks") { exists(hasText("Botanica")) }
        }
        screenshot("index")
        assertEquals("Northbound", hw.ipod.nowPlaying())
        assertTrue(hw.ipod.isPlaying)
        assertEquals(0, hw.ipod.count("4:${Iap.PLAY_SELECTION}"))

        until("songs") { exists(hasTestTag("song-0") and hasClickAction() and isEnabled()) }
        compose.onNodeWithTag("song-1").performClick()
        until("the chosen song plays") { hw.ipod.nowPlaying() != "Northbound" }
        await("track-title", hw.ipod.nowPlaying())
        assertEquals(1, hw.ipod.count("4:${Iap.PLAY_SELECTION}"))
    }

    @Test fun rotationAndRepeatedLaunchKeepOneSession() {
        connect()
        val opened = hw.opens
        scenario.recreate()
        await("track-title", "Northbound")
        inst.targetContext.startActivity(Intent(inst.targetContext, PlayerActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        hw.poke()
        SystemClock.sleep(1500)
        assertEquals(opened, hw.opens)
        assertEquals(0, hw.ipod.closes)
    }

    @Test fun detachClearsTheScreenAndReplugStartsAgain() {
        connect()
        tap("toggle")
        await("playback-state", "PLAYING")
        hw.unplug()
        await("status-headline", "iPod disconnected")
        assertFalse(exists(hasText("Northbound")))
        screenshot("unplugged")
        until("route released") { hw.released == hw.streams }
        hw.plug()
        await("track-title", "Northbound")
    }

    @Test fun diskModeSwitchesOnlyWithReleasedStorage() {
        hw.active = 1
        hw.volumes = listOf("mounted")
        hw.plug()
        await("status-headline", "Eject the iPod storage")
        screenshot("storage")
        assertEquals(0, hw.switches)
        assertEquals(0, hw.opens)

        hw.volumes = listOf("unmounted")
        tap("retry")
        await("track-title", "Northbound")
        assertEquals(1, hw.switches)
    }

    @Test fun detachWhileConnectingLeavesNothingBehind() {
        hw.active = 1
        hw.hold = CountDownLatch(1)
        hw.plug()
        await("status-headline", "Connecting")
        hw.unplug()
        await("status-headline", "iPod disconnected")
        hw.hold?.countDown()
        SystemClock.sleep(500)
        assertEquals(0, hw.switches)
        assertEquals(0, hw.opens)
    }

    @Test fun otherModelsInDiskModeAreLeftAlone() {
        hw.product = 0x1262
        hw.active = 1
        hw.plug()
        await("status-headline", "iPod is in disk mode")
        assertEquals(0, hw.switches)
    }

    @Test fun noAudioInputStillControlsAndSaysWhy() {
        hw.audioProblem = "no USB audio input"
        hw.plug()
        await("track-title", "Northbound")
        await("source", "IPOD · CONTROL ONLY")
        await("notice", "No sound through this device: no USB audio input.")
        tap("toggle")
        await("playback-state", "PLAYING")
    }

    @Test fun authenticationDemandIsReportedNotWorkedAround() {
        hw.ipod.needsAuth = true
        hw.plug()
        await("status-headline", "This iPod requires authentication")
        assertFalse(exists(hasTestTag("toggle")))
    }
}
