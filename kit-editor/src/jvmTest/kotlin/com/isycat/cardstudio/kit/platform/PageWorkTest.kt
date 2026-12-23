package com.isycat.cardstudio.kit.platform

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PageWorkTest {
    @Test
    fun `it's settled only once work has ended and none has followed for a while`() = runTest {
        val fetched = CompletableDeferred<Unit>()
        val decoded = CompletableDeferred<Unit>()
        launch { PageWork.during { fetched.await() } }
        val settled = launch { PageWork.settled() }
        advanceTimeBy(5_000)
        assertFalse(settled.isCompleted, "a file is being fetched")

        fetched.complete(Unit)
        advanceTimeBy(200)
        launch { PageWork.during { decoded.await() } }
        advanceTimeBy(5_000)
        assertFalse(settled.isCompleted, "its picture is being decoded")

        decoded.complete(Unit)
        advanceTimeBy(1_000)
        assertTrue(settled.isCompleted)
    }

    // Only work done ahead waits for the user; a screen the user opened is built while they move the pointer.
    @Test
    fun `work gives way to the user only in the background`() = runTest {
        PageWork.pageUsed()
        val opened = launch { PageWork.giveWay() }
        advanceTimeBy(1)
        assertTrue(opened.isCompleted)

        val end = CompletableDeferred<Unit>()
        val ahead = launch { PageWork.inBackground { end.await() } }
        advanceTimeBy(1)
        PageWork.pageUsed()
        val waiting = launch { PageWork.giveWay() }
        advanceTimeBy(1)
        assertFalse(waiting.isCompleted, "the page is in use")
        // The user opens a screen: the work under way no longer waits.
        end.complete(Unit)
        advanceTimeBy(1)
        assertTrue(ahead.isCompleted && waiting.isCompleted)
    }
}
