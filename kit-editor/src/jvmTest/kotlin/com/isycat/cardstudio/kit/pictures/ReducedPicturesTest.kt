package com.isycat.cardstudio.kit.pictures

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Color
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class ReducedPicturesTest {
    private val whole = filled(400, Color.RED)
    private val half = filled(200, Color.GREEN)
    private val quarter = filled(100, Color.BLUE)

    @Test
    fun `the smallest copy with enough pixels is picked`() {
        ReducedPictures.keep(whole, listOf(half, quarter))
        assertSame(quarter, ReducedPictures.of(whole, 60f))
        assertSame(quarter, ReducedPictures.of(whole, 100f))
        assertSame(half, ReducedPictures.of(whole, 101f))
        assertSame(whole, ReducedPictures.of(whole, 201f))
        assertSame(whole, ReducedPictures.of(whole, 900f))
    }

    @Test
    fun `a picture's size on the canvas picks its copy`() {
        ReducedPictures.keep(whole, listOf(half, quarter))
        // 100 units across, drawn 1, 1.5 and 4 times as large: an export at full size takes the picture itself.
        assertEquals(Color.BLUE, drawn(1f))
        assertEquals(Color.GREEN, drawn(1.5f))
        assertEquals(Color.RED, drawn(4f))
    }

    @Test
    fun `a picture the cache drops loses its copies`() {
        val cache = PictureCache()
        ReducedPictures.keep(whole, listOf(half, quarter))
        cache.put("a", whole)
        cache.put("a", whole)
        assertSame(quarter, ReducedPictures.of(whole, 60f))
        cache.remove("a")
        assertSame(whole, ReducedPictures.of(whole, 60f))
    }

    private fun drawn(scale: Float): Int {
        val surface = Surface.makeRasterN32Premul(400, 400)
        surface.canvas.scale(scale, scale)
        surface.canvas.drawWhole(whole, Rect.makeWH(100f, 100f), SamplingMode.LINEAR, null)
        return Bitmap.makeFromImage(surface.makeImageSnapshot()).getColor(20, 20)
    }

    private fun filled(size: Int, color: Int): Image =
        Surface.makeRasterN32Premul(size, size).apply { canvas.clear(color) }.makeImageSnapshot()
}
