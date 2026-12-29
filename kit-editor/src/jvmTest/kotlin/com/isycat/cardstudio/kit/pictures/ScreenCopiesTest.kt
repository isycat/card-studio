package com.isycat.cardstudio.kit.pictures

import com.isycat.cardstudio.kit.testing.useComposeGraphics
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Color
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A picture kept at the screen's size is made once, and looks as the picture itself does there. */
class ScreenCopiesTest {
    @BeforeTest
    fun graphics() = useComposeGraphics()

    private val sampling = FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)

    private val picture: Image by lazy { drawnPicture() }

    private fun drawnPicture() = Surface.makeRasterN32Premul(1200, 900).run {
        canvas.clear(Color.makeARGB(120, 40, 90, 200))
        for (at in 0 until 1200 step 60) {
            canvas.drawRect(
                Rect.makeXYWH(at.toFloat(), at / 2f, 31f, 300f),
                Paint().apply {
                    color = Color.RED
                },
            )
        }
        makeImageSnapshot()
    }
    private val from = Rect.makeWH(1200f, 900f)
    private val to = Rect.makeXYWH(20.3f, 11.7f, 301.4f, 222.6f)

    private fun drawn(copies: ScreenCopies?, area: IRect, paint: Paint?): IntArray {
        val surface = Surface.makeRasterN32Premul(SIDE, SIDE)
        val canvas = surface.canvas
        canvas.clear(Color.WHITE)
        canvas.translate(7.5f, 3.25f)
        val draw = { canvas.drawPart(picture, from, to, sampling, paint) }
        if (copies == null) draw() else copies.on(canvas, area, draw)
        val bitmap = org.jetbrains.skia.Bitmap.makeFromImage(surface.makeImageSnapshot())
        return IntArray(SIDE * SIDE) { bitmap.getColor(it % SIDE, it / SIDE) }
    }

    private fun difference(one: Int, other: Int) = (0..24 step 8).maxOf { abs((one shr it and 255) - (other shr it and 255)) }

    @Test
    fun `a copy looks as its picture`() = runBlocking {
        val whole = IRect.makeLTRB(0, 0, SIDE, SIDE)
        for (mode in listOf(BlendMode.SRC_OVER, BlendMode.DST_OUT, BlendMode.PLUS, BlendMode.MULTIPLY)) {
            val paint = Paint().apply {
                blendMode = mode
                alpha = 200
            }
            val copies = ScreenCopies()
            repeat(2) { drawn(copies, whole, paint) }
            assertTrue(copies.lacking)
            copies.make()
            val direct = drawn(null, whole, paint)
            val copied = drawn(copies, whole, paint)
            assertFalse(copies.lacking)
            val most = direct.indices.maxOf { difference(direct[it], copied[it]) }
            assertTrue(most <= 3, "$mode differs by $most of 255")
            copies.close()
        }
    }

    @Test
    fun `only the part that shows is kept`() = runBlocking {
        val part = IRect.makeLTRB(100, 50, 200, 120)
        val copies = ScreenCopies()
        drawn(copies, part, null)
        assertFalse(copies.lacking, "a picture drawn once is not worth a copy")
        drawn(copies, part, null)
        assertTrue(copies.lacking)
        copies.make()
        val shown = drawn(copies, part, null)
        val outside = shown.indices.filter { it % SIDE !in 100 until 200 || it / SIDE !in 50 until 120 }
        assertEquals(setOf(Color.WHITE), outside.mapTo(HashSet()) { shown[it] })
        copies.close()
    }

    private companion object {
        const val SIDE = 360
    }
}
