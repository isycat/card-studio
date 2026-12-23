package com.isycat.cardstudio.kit.pictures

import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LosslessFormatTest {
    private val png = Image.makeRaster(ImageInfo(4, 4, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL), ByteArray(64) { it.toByte() }, 16)
        .encodeToData(EncodedImageFormat.PNG)!!.bytes

    // Made with Pillow 13: a 1 × 1 lossless WebP, and a lossy one with alpha (extended: VP8X, ALPH, VP8).
    private val vp8l = Base64.decode("UklGRh4AAABXRUJQVlA4TBEAAAAvAAAAEAdQiirUo4CBiOh/AAA=")
    private val lossy = Base64.decode(
        "UklGRkoAAABXRUJQVlA4WAoAAAAQAAAAAAAAAAAAQUxQSAIAAAAAgFZQOCAiAAAAcAEAnQEqAQABAAFAJiWUAnQBQAAA/vw3gVf31Og+K+AAAA==",
    )

    private fun chunk(type: String, data: ByteArray): ByteArray {
        val length = byteArrayOf(0, 0, 0, data.size.toByte())
        return length + type.encodeToByteArray() + data + ByteArray(4)
    }

    @Test
    fun `an 8 bit PNG and a lossless WebP are lossless`() {
        assertEquals(LosslessFormat.PNG, LosslessFormat.of(png))
        assertEquals(LosslessFormat.WEBP, LosslessFormat.of(vp8l))
    }

    @Test
    fun `a lossy WebP, a JPEG and other bytes aren't`() {
        assertNull(LosslessFormat.of(lossy))
        assertNull(LosslessFormat.of(byteArrayOf(-1, -40, -1, -32) + ByteArray(40)))
        assertNull(LosslessFormat.of(ByteArray(40)))
    }

    @Test
    fun `a PNG with a colour profile, gamma or 16 bits a channel isn't`() {
        val signatureAndHeader = png.copyOfRange(0, 33)
        val rest = png.copyOfRange(33, png.size)
        assertNull(LosslessFormat.of(signatureAndHeader + chunk("iCCP", ByteArray(4)) + rest))
        assertNull(LosslessFormat.of(signatureAndHeader + chunk("gAMA", ByteArray(4)) + rest))
        assertEquals(LosslessFormat.PNG, LosslessFormat.of(signatureAndHeader + chunk("tEXt", ByteArray(4)) + rest))
        assertNull(LosslessFormat.of(png.copyOf().also { it[24] = 16 }))
    }
}
