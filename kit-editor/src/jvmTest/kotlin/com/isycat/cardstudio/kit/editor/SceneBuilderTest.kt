package com.isycat.cardstudio.kit.editor

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import com.isycat.cardstudio.kit.platform.singleThread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import java.util.Collections
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SceneBuilderTest {
    private val renderThreads: MutableList<String> = Collections.synchronizedList(mutableListOf())

    private val scenes =
        SceneBuilder<String, String>(singleThread("test-scenes")) { key ->
            renderThreads += Thread.currentThread().name
            "scene of $key"
        }

    private fun waitFor(condition: () -> Boolean) = runBlocking {
        withTimeout(TIMEOUT_MS) {
            while (!condition()) yield()
        }
    }

    /** plugins pass only a render function; the kit renders off the main thread. */
    @Test
    fun `follows the key, rendering on the scene thread`() {
        val key = mutableStateOf<String?>("pikachu")
        val scope = CoroutineScope(Dispatchers.Default)
        scope.launch { scenes.follow({ key.value }) }
        try {
            waitFor { scenes.scene == "scene of pikachu" && !scenes.busy }

            Snapshot.withMutableSnapshot { key.value = "mew" }
            waitFor { scenes.scene == "scene of mew" && !scenes.busy }

            Snapshot.withMutableSnapshot { key.value = null }
            waitFor { scenes.scene == null }
            assertNull(scenes.scene)
        } finally {
            scope.cancel()
        }
        assertTrue(renderThreads.isNotEmpty())
        assertTrue(renderThreads.all { it.startsWith("test-scenes") }, "$renderThreads")
    }

    /**
     * a dragged picture only moved on the card once the mouse stopped, as each change restarted a
     * wait. Changes made while a scene renders are folded into the newest, rendered as soon as the thread is free.
     */
    @Test
    fun `renders the newest change once the scene being rendered is done`() {
        val rendered = Collections.synchronizedList(mutableListOf<String>())
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val slow =
            SceneBuilder<String, String>(singleThread("slow-scenes")) { key ->
                rendered += key
                if (key == "drag 0") {
                    started.countDown()
                    release.await()
                }
                "scene of $key"
            }
        val key = mutableStateOf<String?>("drag 0")
        val scope = CoroutineScope(Dispatchers.Default)
        scope.launch { slow.follow({ key.value }) }
        try {
            started.await()
            (1..5).forEach { step ->
                Snapshot.withMutableSnapshot { key.value = "drag $step" }
                Snapshot.sendApplyNotifications()
            }
            release.countDown()
            waitFor { slow.scene == "scene of drag 5" && !slow.busy }
            // At most one change seen before the newest (all were made before the first render ended) is rendered between.
            assertEquals("drag 0", rendered.first())
            assertEquals("drag 5", rendered.last())
            assertTrue(rendered.size <= 3, "changes waiting are folded into the newest: $rendered")
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `prepares each scene before it renders it, on screen and for an export`() {
        val steps = Collections.synchronizedList(mutableListOf<String>())
        val prepared =
            SceneBuilder<String, String>(singleThread("prepared-scenes"), prepare = { steps += "prepare $it" }) { key ->
                steps += "render $key"
                "scene of $key"
            }
        assertEquals("scene of mew", runBlocking { prepared.withScene("mew") { it } })
        assertEquals(listOf("prepare mew", "render mew"), steps.toList())
        steps.clear()
        val scope = CoroutineScope(Dispatchers.Default)
        scope.launch { prepared.follow({ "eevee" }) }
        try {
            waitFor { prepared.scene == "scene of eevee" }
            assertEquals(listOf("prepare eevee", "render eevee"), steps.toList())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `renders a scene on the scene thread for an export`() {
        val thread = runBlocking { scenes.withScene("mew") { Thread.currentThread().name to it } }
        assertTrue(thread.first.startsWith("test-scenes"), thread.first)
        assertEquals("scene of mew", thread.second)
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
