package com.isycat.cardstudio.kit.ui

import androidx.compose.material3.Text
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.isycat.cardstudio.kit.platform.Backoff
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class LoadingTest {
    private class Flaky(private val failures: Int) {
        var tries = 0

        fun load() {
            if (++tries <= failures) error("Failed to fetch")
        }
    }

    @Test
    fun `the wait doubles from a second up to half a minute`() {
        assertEquals(listOf(1, 2, 4, 8, 16, 30, 30, 30), (1..8).map(Backoff::waitSeconds))
    }

    @Test
    fun `a fetch that fails is tried again after each wait until it answers`() = runTest {
        val site = Flaky(failures = 2)
        assertEquals("designs", Backoff.retried { site.load().let { "designs" } })
        assertEquals(3, site.tries)
        assertEquals(3_000L, currentTime)
    }

    /** the Riftbound tab said its designs couldn't be loaded while the server restarted, and stayed so. */
    @Test
    fun `a load that fails says why, counts down and tries again by itself`() = runTest {
        val site = Flaky(failures = 2)
        val loading = Loading { site.load() }
        launch { loading.run() }
        runCurrent()
        assertEquals(Loading.State.Failed("Failed to fetch", 1), loading.state)
        advanceTimeBy(1_001)
        assertEquals(Loading.State.Failed("Failed to fetch", 2), loading.state)
        advanceTimeBy(1_000)
        assertEquals(Loading.State.Failed("Failed to fetch", 1), loading.state)
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(Loading.State.Done, loading.state)
        assertEquals(3, site.tries)
    }

    @Test
    fun `retry tries again at once`() = runTest {
        val site = Flaky(failures = 5)
        val loading = Loading { site.load() }
        launch { loading.run() }
        runCurrent()
        repeat(4) {
            loading.retry()
            runCurrent()
        }
        assertEquals(5, site.tries)
        assertEquals(0L, currentTime)
        loading.retry()
        runCurrent()
        assertEquals(Loading.State.Done, loading.state)
    }

    @Test
    fun `the screen shows what failed and its Retry button, then what was loaded`() = runComposeUiTest {
        val site = Flaky(failures = 1)
        mainClock.autoAdvance = false
        setContent {
            WhenLoaded("the card designs", "riftbound/", done = false, load = { site.load() }) { Text("The editor") }
        }
        mainClock.advanceTimeByFrame()
        onNodeWithText("The card designs couldn't be loaded").assertExists()
        onNodeWithText("Failed to fetch. Trying again in 1 second.").assertExists()
        onNodeWithText("Retry").performClick()
        mainClock.advanceTimeByFrame()
        waitForIdle()
        onNodeWithText("The editor").assertExists()
        assertEquals(2, site.tries)
    }
}
