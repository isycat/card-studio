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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.isycat.cardstudio.kit.testing.useComposeGraphics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
                while (!still.ready(asked) || !still.rested) delay(5)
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
        assertEquals(before, scene.drawn)
        show(wanted!!)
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

    /** A card with a mark that an edit moves, over a ground that stays. */
    private class Marked(val at: Float) : PreviewScene by Scene(Color.Red) {
        override val size = Size(1000f, 1400f)

        override fun draw(scope: DrawScope, layer: String?) {
            scope.drawRect(Color.Red, size = size)
            scope.drawRect(Color.Blue, Offset(at, 300f), Size(40f, 40f))
        }
    }

    private fun pixels(still: StillCard, scale: Float = 1f): List<Int> {
        val image = ImageBitmap(1000, 1400)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(1000f, 1400f)) {
            still.drawOn(this, Offset.Zero, scale)
        }
        return image.toPixelMap().buffer.toList()
    }

    @Test
    fun `an edit paints only the parts that change, and comes out as a whole drawing`() = following { still, show ->
        val area = IntRect(0, 0, 1000, 1400)
        show(StillCard.Wanted(look(Marked(300f)), 1f, area))
        val before = still.placed(Offset.Zero, 1f, IntSize(1000, 1400)).last().tiles
        // The mark goes from one part to the next.
        val edited = StillCard.Wanted(look(Marked(600f)), 1f, area)
        wanted = edited
        Snapshot.sendApplyNotifications()
        while (!still.ready(edited)) delay(1)
        val step = still.placed(Offset.Zero, 1f, IntSize(1000, 1400)).last().tiles
        assertEquals(2, step.count { it !in before })
        val shown = pixels(still)
        show(edited)
        assertEquals(step.toSet(), still.placed(Offset.Zero, 1f, IntSize(1000, 1400)).last().tiles.toSet())
        assertEquals(pixels(still), shown)
    }

    /** A card with something else on every part of it, too large for one part. */
    private class Detailed : PreviewScene by Scene(Color.Red) {
        override val size = Size(1000f, 1400f)

        override fun draw(scope: DrawScope, layer: String?) {
            scope.drawRect(Color.Red, size = size)
            for (y in 0 until 28) for (x in 0 until 20) scope.drawCircle(Color(x * 12, y * 9, 120), 21f, Offset(x * 50f + 25, y * 50f + 25))
        }
    }

    private fun StillCard.sharp(scale: Float) = placed(Offset.Zero, scale, IntSize(1000, 1400)).last().takeIf {
        it.scale == 1f
    }?.tiles.orEmpty()

    @Test
    fun `after a zoom the parts nearest the pointer come first, and at rest it is a whole drawing`() = runBlocking {
        val look = look(Detailed())
        val area = IntRect(0, 0, 1000, 1400)
        val pointer = Offset(900f, 100f)
        val still = StillCard(Dispatchers.Default)
        val job = launch { still.follow({ pointer }) { wanted } }
        withTimeout(20_000) {
            wanted = StillCard.Wanted(look, 1f, area)
            Snapshot.sendApplyNotifications()
            while (!still.settled) delay(1)
            val zoomed = StillCard.Wanted(look, 1.3f, area)
            wanted = zoomed
            Snapshot.sendApplyNotifications()
            val order = LinkedHashSet<IntOffset>()
            while (!still.ready(zoomed)) {
                still.sharp(1.3f).mapTo(order) { IntOffset(it.x / TILE, it.y / TILE) }
                delay(1)
            }
            // Several are painted at once, so the first is one of the nearest few.
            order.firstOrNull()?.let { assertTrue(it.x >= 2 && it.y <= 1, "$it came first") }
            while (!still.settled) delay(1)
        }
        val shown = pixels(still, 1.3f)
        job.cancel()
        still.close()
        assertEquals(fresh(look, 1.3f, area), shown)
    }

    /** [look] as a new preview draws it. */
    private suspend fun fresh(look: CardLook, scale: Float, area: IntRect): List<Int> = coroutineScope {
        val still = StillCard(Dispatchers.Default)
        val job = launch { still.follow { StillCard.Wanted(look, scale, area) } }
        while (!still.settled) delay(1)
        pixels(still, scale).also {
            job.cancel()
            still.close()
        }
    }

    @Test
    fun `a zoom that goes on drops what is not painted yet`() = following { still, show ->
        val look = look(Detailed())
        val area = IntRect(0, 0, 1000, 1400)
        show(StillCard.Wanted(look, 1f, area))
        while (!still.settled) delay(1)
        val before = still.painted
        for (step in 1..10) {
            wanted = StillCard.Wanted(look, 1f + step / 20f, area)
            Snapshot.sendApplyNotifications()
            delay(2)
        }
        val last = wanted!!
        while (!still.ready(last)) delay(1)
        // What shows, once, and at most what was being painted as each step came.
        assertTrue(still.painted - before <= 2 * cellsOf(area).size, "${still.painted - before} parts were painted")
        while (!still.settled) delay(1)
    }

    @Test
    fun `a zoom out and in again shows nothing coarser than the whole card`() = following { still, show ->
        val look = look(Detailed())
        val area = IntRect(0, 0, 1000, 1400)
        show(StillCard.Wanted(look, 0.1f, IntRect(0, 0, 100, 140)))
        while (!still.settled) delay(1)
        val zoomed = StillCard.Wanted(look, 1f, area)
        wanted = zoomed
        Snapshot.sendApplyNotifications()
        do {
            val coarsest = still.placed(Offset.Zero, 1f, IntSize(1000, 1400)).maxOf { it.scale }
            assertTrue(coarsest < 1.1f, "a picture shows $coarsest times its size")
            delay(1)
        } while (!still.ready(zoomed))
        while (!still.settled) delay(1)
    }

    @Test
    fun `steps of an edit paint what they change and nothing else`() = following { still, show ->
        val area = IntRect(0, 0, 1000, 1400)
        show(StillCard.Wanted(look(Marked(300f)), 1f, area))
        while (!still.settled) delay(1)
        val before = still.painted
        repeat(10) { step ->
            val asked = StillCard.Wanted(look(Marked(301f + step)), 1f, area)
            wanted = asked
            Snapshot.sendApplyNotifications()
            while (!still.ready(asked)) delay(1)
        }
        assertEquals(10, still.painted - before)
        assertEquals(fresh(look(Marked(310f)), 1f, area), pixels(still))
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
