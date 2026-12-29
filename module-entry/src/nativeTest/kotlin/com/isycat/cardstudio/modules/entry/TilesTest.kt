@file:OptIn(ExperimentalForeignApi::class, InternalComposeUiApi::class)

package com.isycat.cardstudio.modules.entry

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.unit.IntRect
import com.isycat.cardstudio.modules.ViewSize
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.get
import kotlinx.cinterop.toCPointer
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Picture
import org.jetbrains.skia.PictureRecorder
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import org.jetbrains.skia.Rect as SkiaRect

/** What is painted again of a view as it changes. */
class TilesTest {
    @BeforeTest
    fun start() = registerSkikoComposeImplementation()

    private val size = ViewSize(700, 600, 1f, 1f)

    /** A view as a person has it: [tiles] painted from drawing to drawing. */
    private inner class View {
        val changes = ViewChanges()
        val tiles = Tiles()
        var number = 0L
        private val pixels = IntArray(size.width * size.height)

        /** Draws [spots]; the areas that changed. */
        fun drawn(spots: List<Spot>): Pair<Picture, List<IntRect>?> {
            val recorder = PictureRecorder()
            val canvas = recorder.beginRecording(SkiaRect.makeWH(size.width.toFloat(), size.height.toFloat()))
            val areas = changes.draw(canvas, size) { all -> spots.forEach { it.drawOn(all) } }
            return recorder.finishRecordingAsPicture().also { recorder.close() } to areas
        }

        suspend fun paint(picture: Picture, pointer: Offset? = null, waiting: Boolean = false) =
            tiles.paintAll(picture, size, pointer, { waiting }) { ++number }

        /** How many tiles the program is given that has none after [seen]. */
        fun given(seen: Long) = tiles.since(seen, number, emptyList()).tiles.size

        private fun CPointer<ByteVar>.pixel(at: Int) =
            (0..3).fold(0) { all, part -> all or ((this[at + part].toInt() and 0xff) shl part * 8) }

        fun shown(): IntArray {
            for (tile in tiles.since(0, number, emptyList()).tiles) {
                val from = tile.address.toCPointer<ByteVar>()
                for (at in 0 until tile.width * tile.height) {
                    val x = at % tile.width
                    val y = at / tile.width
                    pixels[(tile.y + y) * size.width + tile.x + x] = from?.pixel(y * tile.rowBytes + x * 4) ?: 0
                }
            }
            tiles.release()
            return pixels.copyOf()
        }
    }

    /** A box on whole pixels: a curve's edge is rounded otherwise where a part of it is painted. */
    private data class Spot(val x: Float, val y: Float, val color: Color) {
        fun drawOn(canvas: Canvas) = canvas.drawRect(Rect(x, y, x + 90f, y + 40f), Paint().also { it.color = color })
    }

    private suspend fun whole(spots: List<Spot>) = View().run {
        paint(drawn(spots).first)
        shown()
    }

    @Test
    fun onlyWhatChangedIsPainted() = runBlocking {
        val view = View()
        val still = Spot(20f, 20f, Color.Red)
        val (first, all) = view.drawn(listOf(still, Spot(560f, 520f, Color.Blue)))
        assertEquals(null, all, "there is nothing to compare the first drawing with")
        view.tiles.changed(size, all)
        view.paint(first)
        val seen = view.number
        val now = listOf(still, Spot(570f, 520f, Color.Blue))
        val (second, areas) = view.drawn(now)
        assertEquals(1, areas?.size)
        view.tiles.changed(size, areas)
        view.paint(second)
        assertEquals(1, view.given(seen))
        assertContentEquals(whole(now), view.shown())
        // The same drawing once more paints nothing.
        val before = view.number
        val (third, none) = view.drawn(now)
        assertEquals(emptyList(), none)
        view.tiles.changed(size, none)
        view.paint(third)
        assertEquals(before, view.number)
    }

    /** What nobody said has changed stays as it was: the painting asks for no more than it is told of. */
    @Test
    fun paintsInsideTheChangedAreasAlone() = runBlocking {
        val view = View()
        view.paint(view.drawn(listOf(Spot(20f, 20f, Color.Red), Spot(120f, 100f, Color.Red))).first)
        view.tiles.changed(size, listOf(IntRect(10, 10, 115, 70)))
        view.paint(view.drawn(listOf(Spot(20f, 20f, Color.Blue), Spot(120f, 100f, Color.Blue))).first)
        assertContentEquals(whole(listOf(Spot(20f, 20f, Color.Blue), Spot(120f, 100f, Color.Red))), view.shown())
    }

    /** Drawings that come faster than they are painted: what was left out of one is painted with a later one. */
    @Test
    fun nothingOldIsLeftWhereDrawingsAreSkipped() = runBlocking {
        val random = Random(7)
        val view = View()
        var spots = List(12) { Spot(random.nextInt(600).toFloat(), random.nextInt(550).toFloat(), Color(0x80FF4020)) }
        repeat(60) { step ->
            val at = random.nextInt(spots.size)
            spots =
                spots.toMutableList().also {
                    it[at] = Spot(random.nextInt(600).toFloat(), random.nextInt(550).toFloat(), Color(0x8020A0FF))
                }
            val (picture, areas) = view.drawn(spots)
            view.tiles.changed(size, areas)
            if (step % 3 != 1) view.paint(picture, Offset(300f, 300f), waiting = step % 3 == 0)
            if (step % 3 == 2) assertContentEquals(whole(spots), view.shown(), "step $step")
            picture.close()
        }
    }
}
