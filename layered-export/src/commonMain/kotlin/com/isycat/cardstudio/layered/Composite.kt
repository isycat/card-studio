package com.isycat.cardstudio.layered

import kotlin.math.roundToInt

/**
 * The layers over each other (each over the ones before it, source over), one canvas row at a time so a full-size
 * picture never needs a canvas of its own: the flattened image a .psd carries and the thumbnail an .afphoto shows.
 */
internal class Composite(val width: Int, val height: Int, private val layers: List<PixelLayer>) {
    /** Row [y] as premultiplied RGBA from 0 to 1, into [out] (width x 4 floats). */
    fun premultipliedRow(y: Int, out: FloatArray) {
        out.fill(0f)
        for (layer in layers) {
            val row = y - layer.y
            if (row !in 0 until layer.height) continue
            val from = maxOf(0, layer.x)
            val to = minOf(width, layer.x + layer.width)
            val base = row * layer.width * PixelLayer.CHANNELS
            for (x in from until to) {
                val src = base + (x - layer.x) * PixelLayer.CHANNELS
                val alpha = layer.rgba.unsigned(src + PixelLayer.ALPHA) / MAX
                if (alpha == 0f) continue
                val dst = x * PixelLayer.CHANNELS
                val keep = 1 - alpha
                for (c in 0 until PixelLayer.ALPHA) out[dst + c] = out[dst + c] * keep + layer.rgba.unsigned(src + c) / MAX * alpha
                out[dst + PixelLayer.ALPHA] = out[dst + PixelLayer.ALPHA] * keep + alpha
            }
        }
    }

    /** Row [y] as straight RGBA bytes, into [out] (width x 4), using [scratch] (width x 4 floats). */
    fun straightRow(y: Int, out: ByteArray, scratch: FloatArray) {
        premultipliedRow(y, scratch)
        for (x in 0 until width) {
            val i = x * PixelLayer.CHANNELS
            val alpha = scratch[i + PixelLayer.ALPHA]
            for (c in 0 until PixelLayer.ALPHA) {
                out[i + c] = if (alpha > 0) toByte(scratch[i + c] / alpha) else 0
            }
            out[i + PixelLayer.ALPHA] = toByte(alpha)
        }
    }

    companion object {
        const val MAX = 255f
        const val MAX_BYTE = 255

        fun toByte(value: Float): Byte = (value * MAX).roundToInt().coerceIn(0, MAX_BYTE).toByte()
    }
}

internal fun ByteArray.unsigned(index: Int): Int = this[index].toInt() and BYTE_MASK

private const val BYTE_MASK = 0xFF
