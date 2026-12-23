package com.isycat.cardstudio.kit.pictures

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.lang.management.ManagementFactory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PictureCacheTest {
    // A PNG [w] by [h] pixels.
    private fun png(w: Int, h: Int): ByteArray {
        val bitmap = Bitmap().apply { allocPixels(ImageInfo.makeN32Premul(w, h)) }
        return checkNotNull(Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG)).bytes
    }

    @Test
    fun `a picture is decoded into its pixels once, not left for each draw to decode`() {
        val bytes = png(40, 30)
        // An image made straight from the bytes holds no pixels until it's drawn, and loses them again with Skia's cache.
        assertNull(Image.makeFromEncoded(bytes).peekPixels())
        val raster = assertNotNull(rasterOf(bytes))
        assertNotNull(raster.peekPixels())
        assertEquals(40, raster.width)
    }

    @Test
    fun `decoding frees what it made on the way at once, not when the garbage collector next runs`() {
        // Noise, so the PNG stays as big as its pixels: each decode made about 8 MB of native memory on the way.
        val side = 1024
        val noise = Random(1).nextBytes(side * side * 4)
        val image = Image.makeRaster(ImageInfo.makeN32Premul(side, side), noise, side * 4)
        val bytes = checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).bytes
        assertNotNull(rasterOf(bytes)).close()
        val before = committedBytes()
        repeat(DECODES) { assertNotNull(rasterOf(bytes)).close() }
        val grown = committedBytes() - before
        assertTrue(grown < GROWTH_LIMIT, "$DECODES decodes, each closed, left ${grown shr 20} MB committed")
    }

    // The memory the process has committed, native and Java.
    private fun committedBytes(): Long =
        (ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean).committedVirtualMemorySize

    @Test
    fun `what isn't a picture decodes to nothing`() {
        assertNull(rasterOf(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `past its limit the cache lets the oldest picture go, the one read last kept`() {
        // Room for two 10 x 10 pictures, at four bytes a pixel.
        val cache = PictureCache(limit = 800)
        val a = cache.put("a", rasterOf(png(10, 10)))
        cache.put("b", rasterOf(png(10, 10)))
        assertSame(a, cache["a"]?.image) // read, so "b" is the oldest now
        cache.put("c", rasterOf(png(10, 10)))
        assertNull(cache["b"])
        assertNotNull(cache["a"])
        assertNotNull(cache["c"])
        assertEquals(800L, cache.bytes)
    }

    @Test
    fun `a picture bigger than the whole cache is still kept, alone`() {
        val cache = PictureCache(limit = 100)
        cache.put("small", rasterOf(png(2, 2)))
        cache.put("big", rasterOf(png(20, 20)))
        assertNull(cache["small"])
        assertNotNull(cache["big"])
    }

    @Test
    fun `a picture that couldn't be read is kept as nothing, so it isn't read again`() {
        val cache = PictureCache()
        var reads = 0
        repeat(2) { cache.getOrPut("broken") { reads++.let { null } } }
        assertEquals(1, reads)
    }

    private companion object {
        const val DECODES = 50
        const val GROWTH_LIMIT = 100L shl 20
    }
}
