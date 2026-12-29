package com.isycat.cardstudio.kit.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.isycat.cardstudio.kit.testing.useComposeGraphics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The card is drawn when it changes or a zoom has come to rest, and at no other time. */
class StillCardTest {
    @BeforeTest
    fun graphics() = useComposeGraphics()

    private class Scene(val color: Color) : PreviewScene {
        var drawn = 0
        override val size = Size(100f, 200f)
        override val cornerShare = 0f

        override fun partAt(at: Offset): PreviewPart? = null

        override fun boundsOf(key: String): Rect? = null

        override fun draw(scope: DrawScope, layer: String?) {
            drawn++
            scope.drawRect(color)
        }
    }

    private fun look(scene: PreviewScene) = CardLook(scene, ShownLayers(), emptyList(), null, 1f)

    private var wanted by mutableStateOf<StillCard.Wanted?>(null)

    private fun StillCard.drawOn(scope: DrawScope, at: Offset, scale: Float) =
        placed(at, scale, IntSize(scope.size.width.toInt(), scope.size.height.toInt())).forEach { it.drawOn(scope) }

    private fun shown(still: StillCard, at: Offset, scale: Float): Color {
        val image = ImageBitmap(60, 60)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(60f, 60f)) { still.drawOn(this, at, scale) }
        return image.toPixelMap()[30, 30]
    }

    private fun following(test: suspend (StillCard, suspend (StillCard.Wanted) -> Unit) -> Unit) = runBlocking {
        val still = StillCard(Dispatchers.Default)
        val job = launch { still.follow { wanted } }
        withTimeout(20_000) {
            test(still) { asked ->
                wanted = asked
                Snapshot.sendApplyNotifications()
                while (!still.ready(asked)) delay(5)
                delay(50)
            }
        }
        job.cancel()
        still.close()
    }

    @Test
    fun `panning and pointing never draw the card`() = following { still, show ->
        val scene = Scene(Color.Red)
        show(StillCard.Wanted(look(scene), 1f, IntRect(0, 0, 60, 60)))
        val once = scene.drawn
        repeat(20) { step ->
            show(StillCard.Wanted(look(scene), 1f, IntRect(step, step, 60 + step, 60 + step)))
            assertEquals(Color.Red, shown(still, Offset(-step.toFloat(), -step.toFloat()), 1f))
        }
        assertEquals(once, scene.drawn)
    }

    @Test
    fun `a zoom draws the card once, when it rests`() = following { still, show ->
        val scene = Scene(Color.Red)
        val area = IntRect(0, 0, 60, 60)
        show(StillCard.Wanted(look(scene), 1f, area))
        val before = scene.drawn
        for (step in 1..10) {
            wanted = StillCard.Wanted(look(scene), 1f + step / 10f, area)
            Snapshot.sendApplyNotifications()
            assertEquals(Color.Red, shown(still, Offset.Zero, 1f + step / 10f), "the picture before it shows meanwhile")
            delay(5)
        }
        show(wanted!!)
        assertEquals(1, scene.drawn - before)
    }

    @Test
    fun `an edit is shown`() = following { still, show ->
        val area = IntRect(0, 0, 60, 60)
        show(StillCard.Wanted(look(Scene(Color.Red)), 1f, area))
        show(StillCard.Wanted(look(Scene(Color.Blue)), 1f, area))
        assertEquals(Color.Blue, shown(still, Offset.Zero, 1f))
    }

    @Test
    fun `an edit is drawn where it shows first, and all of it once it rests`() = following { still, show ->
        val area = IntRect(0, 0, 60, 60)
        show(StillCard.Wanted(look(Scene(Color.Red)), 1f, area))
        val edited = look(Scene(Color.Blue))
        show(StillCard.Wanted(edited, 1f, area))
        val below = StillCard.Wanted(edited, 1f, IntRect(0, 140, 60, 200))
        while (!still.ready(below)) delay(5)
        assertEquals(Color.Blue, shown(still, Offset(0f, -140f), 1f))
        // The picture is painted in parts: none is left out.
        assertEquals(List(200) { Color.Blue }, column(still))
    }

    private fun column(still: StillCard): List<Color> {
        val image = ImageBitmap(60, 200)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(60f, 200f)) { still.drawOn(this, Offset.Zero, 1f) }
        return image.toPixelMap().let { map -> List(200) { map[30, it] } }
    }

    @Test
    fun `a pan moves the pictures there are`() = following { still, show ->
        val look = look(Scene(Color.Red))
        show(StillCard.Wanted(look, 1f, IntRect(0, 0, 60, 60)))
        val before = still.placed(Offset.Zero, 1f, IntSize(60, 60)).flatMap { it.tiles }
        repeat(20) { step ->
            show(StillCard.Wanted(look, 1f, IntRect(step, step, 60 + step, 60 + step)))
            val moved = still.placed(Offset(-step.toFloat(), -step.toFloat()), 1f, IntSize(60, 60))
            assertEquals(before, moved.flatMap { it.tiles })
        }
    }

    /** Every scale of a zoom, on parts of a size that no scale makes whole pixels of. */
    @Test
    fun `no seam shows between the parts of a picture`() = following { still, show ->
        val scene = object : PreviewScene by Scene(Color.Red) {
            override val size = Size(1300f, 1300f)
            override fun draw(scope: DrawScope, layer: String?) = scope.drawRect(Color.Red, size = size)
        }
        show(StillCard.Wanted(look(scene), 1f, IntRect(0, 0, 60, 60)))
        for (step in 0..40) {
            val scale = 0.8f + step * 0.013f
            for (at in listOf(490f, 1000f)) {
                val image = ImageBitmap(60, 60)
                CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(60f, 60f)) {
                    still.drawOn(this, Offset(-at * scale, -at * scale), scale)
                }
                val pixels = image.toPixelMap()
                assertEquals(setOf(Color.Red), (0 until 3600).mapTo(HashSet()) { pixels[it % 60, it / 60] }, "scale $scale at $at")
            }
        }
    }
}
