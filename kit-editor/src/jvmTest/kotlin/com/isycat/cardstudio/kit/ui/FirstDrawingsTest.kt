package com.isycat.cardstudio.kit.ui

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.isycat.cardstudio.kit.testing.useComposeGraphics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class FirstDrawingsTest {
    @BeforeTest
    fun graphics() = useComposeGraphics()

    private val drawn = mutableListOf<String>()

    private inner class Scene(private vararg val parts: String) : PreviewScene by Blank {
        override val drawings = parts.toList()

        override fun drawPart(scope: DrawScope, index: Int) {
            drawn += parts[index]
        }
    }

    private object Blank : PreviewScene {
        override val size = Size(10f, 10f)
        override val cornerShare = 0f

        override fun partAt(at: Offset): PreviewPart? = null

        override fun boundsOf(key: String): Rect? = null

        override fun draw(scope: DrawScope, layer: String?) = Unit
    }

    // Runs [FirstDrawings.draw] for [scene], drawing what's hidden in each of [frames] frames.
    private fun FirstDrawings.run(scene: PreviewScene, frames: Int) = runBlocking {
        val clock = BroadcastFrameClock()
        val job = CoroutineScope(Dispatchers.Unconfined + clock).launch(start = CoroutineStart.UNDISPATCHED) { draw(scene) }
        repeat(frames) { frame ->
            clock.sendFrame(frame.toLong())
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(ImageBitmap(1, 1)), Size(1f, 1f)) { hidden?.draw(this) }
        }
        job.cancel()
    }

    @Test
    fun `a scene is shown once each of its parts has been drawn in a frame of its own`() {
        val drawings = FirstDrawings(inTurn = true)
        val first = Scene("frame", "name")
        assertNull(drawings.of(first))
        drawings.run(first, frames = 2)
        assertEquals(listOf("frame", "name"), drawn)
        drawings.run(first, frames = 1)
        assertSame(first, drawings.of(first))
        assertNull(drawings.hidden)
    }

    @Test
    fun `an edit is shown at once, and a new part only holds back the scene it's in`() {
        val drawings = FirstDrawings(inTurn = true)
        val first = Scene("frame", "name")
        drawings.run(first, frames = 3)
        val edited = Scene("frame", "name")
        assertSame(edited, drawings.of(edited), "no part of it is new")
        val added = Scene("frame", "art:0", "name")
        assertSame(edited, drawings.of(added), "the one before stays")
        drawn.clear()
        drawings.run(added, frames = 2)
        assertEquals(listOf("art:0"), drawn, "only what's new")
        assertSame(added, drawings.of(added))
    }

    @Test
    fun `every scene is shown at once where drawing has a thread of its own`() {
        val scene = Scene("frame")
        assertSame(scene, FirstDrawings(inTurn = false).of(scene))
    }
}
