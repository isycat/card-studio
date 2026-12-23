package com.isycat.cardstudio.kit.pictures

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PictureDecodingTest {
    // A picture with every alpha, soft and see-through pixels among them, as a PNG.
    private val width = 97
    private val height = 61
    private val rgba = Random(3).let { r -> ByteArray(width * height * 4) { r.nextInt(256).toByte() } }
    private val png = Image.makeRaster(ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL), rgba, width * 4)
        .encodeToData(EncodedImageFormat.PNG)!!.bytes

    private fun all(image: Image, colorType: ColorType, alphaType: ColorAlphaType, bytes: Int): ByteArray {
        val bitmap = Bitmap.makeFromImage(image)
        return bitmap.readPixels(ImageInfo(image.width, image.height, colorType, alphaType), image.width * bytes, 0, 0)!!
    }

    @Test
    fun `a box's pixels are the whole picture's in that box`() {
        val image = rasterOf(png)!!
        val whole = all(image, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL, 4)
        val (left, top, w, h) = listOf(13, 7, 40, 29)
        val box = pixelsOf(image, left, top, ImageInfo(w, h, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL))!!
        val expected = ByteArray(w * h * 4) { i -> whole[((top + i / (w * 4)) * width + left) * 4 + i % (w * 4)] }
        assertContentEquals(expected, box)
    }

    @Test
    fun `a box's alpha is the whole picture's alpha in that box, rows and columns too`() {
        val image = rasterOf(png)!!
        val whole = all(image, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL, 4)
        fun expected(left: Int, top: Int, w: Int, h: Int) = ByteArray(w * h) { i -> whole[((top + i / w) * width + left + i % w) * 4 + 3] }
        assertContentEquals(expected(5, 9, 31, 17), alphaOf(image, 5, 9, 31, 17))
        assertContentEquals(expected(0, 30, width, 1), alphaOf(image, 0, 30, width, 1))
        assertContentEquals(expected(48, 0, 1, height), alphaOf(image, 48, 0, 1, height))
    }

    @Test
    fun `decodePicture on the desktop gives rasterOf's and storedPixelsOf's pixels`() {
        var decoded: Image? = null
        decodePicture(png) { decoded = it }
        assertContentEquals(
            all(rasterOf(png)!!, ColorType.RGBA_8888, ColorAlphaType.PREMUL, 4),
            all(decoded!!, ColorType.RGBA_8888, ColorAlphaType.PREMUL, 4),
        )
        var stored: Image? = null
        decodePicture(png, stored = true) { stored = it }
        // Read as they are: the file's own bytes, taken as premultiplied.
        assertContentEquals(rgba, all(assertNotNull(stored), ColorType.RGBA_8888, ColorAlphaType.PREMUL, 4))
    }

    @Test
    fun `bytes that aren't a picture decode to null`() {
        var decoded: Image? = rasterOf(png)
        decodePicture(byteArrayOf(1, 2, 3)) { decoded = it }
        assertNull(decoded)
    }
}
