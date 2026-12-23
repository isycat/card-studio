package com.isycat.cardstudio.layered.afphoto

import com.isycat.cardstudio.layered.ByteWriter
import com.isycat.cardstudio.layered.Composite
import com.isycat.cardstudio.layered.crc32
import com.isycat.cardstudio.layered.latin1

/** The picture an .afphoto shows before it's opened: the layers flattened, 512 pixels on the long side, as a PNG. */
internal object Thumbnail {
    fun of(composite: Composite, longSide: Int = LONG_SIDE): ByteArray {
        val (w, h) = composite.width to composite.height
        val (tw, th) = if (w >= h) longSide to maxOf(1, h * longSide / w) else maxOf(1, w * longSide / h) to longSide
        val columns = areaWeights(tw, w)
        // Which thumbnail rows each canvas row adds to, and how much.
        val into = Array(h) { mutableListOf<Pair<Int, Float>>() }
        areaWeights(th, h).forEachIndexed { i, (start, weights) -> weights.forEachIndexed { k, weight -> into[start + k] += i to weight } }
        val acc = Array(th) { FloatArray(tw * CHANNELS) }
        val row = FloatArray(w * CHANNELS)
        val narrow = FloatArray(tw * CHANNELS)
        for (y in 0 until h) {
            if (into[y].isEmpty()) continue
            composite.premultipliedRow(y, row)
            narrowed(row, columns, narrow)
            for ((i, weight) in into[y]) {
                val target = acc[i]
                for (j in target.indices) target[j] += narrow[j] * weight
            }
        }
        return png(straight(acc, tw, th), tw, th)
    }

    /** [row] (premultiplied) resampled to the thumbnail's width, into [out]. */
    private fun narrowed(row: FloatArray, columns: List<Pair<Int, FloatArray>>, out: FloatArray) {
        out.fill(0f)
        columns.forEachIndexed { x, (start, weights) ->
            weights.forEachIndexed { k, weight ->
                val s = (start + k) * CHANNELS
                for (c in 0 until CHANNELS) out[x * CHANNELS + c] += row[s + c] * weight
            }
        }
    }

    /** The premultiplied rows as straight RGBA bytes. */
    private fun straight(rows: Array<FloatArray>, tw: Int, th: Int): ByteArray {
        val rgba = ByteArray(tw * th * CHANNELS)
        for (pixel in 0 until tw * th) {
            val row = rows[pixel / tw]
            val i = (pixel % tw) * CHANNELS
            val a = row[i + ALPHA]
            val o = pixel * CHANNELS
            for (c in 0 until ALPHA) rgba[o + c] = if (a > 0) toByte(row[i + c] / a) else 0
            rgba[o + ALPHA] = toByte(a)
        }
        return rgba
    }

    private fun toByte(v: Float): Byte = Composite.toByte(v)

    /** For each of [nOut] pixels, the first of [nIn] it covers and how much of each it covers (summing to 1). */
    private fun areaWeights(nOut: Int, nIn: Int): List<Pair<Int, FloatArray>> {
        val scale = nIn.toDouble() / nOut
        return (0 until nOut).map { i ->
            val lo = i * scale
            val hi = (i + 1) * scale
            val first = lo.toInt().coerceIn(0, nIn - 1)
            val last = (kotlin.math.ceil(hi).toInt() - 1).coerceIn(first, nIn - 1)
            val weights = DoubleArray(last - first + 1) { k ->
                val j = first + k
                (minOf(hi, j + 1.0) - maxOf(lo, j.toDouble())).coerceAtLeast(0.0)
            }
            val sum = weights.sum()
            first to FloatArray(weights.size) { (weights[it] / sum).toFloat() }
        }
    }

    /** A PNG as Affinity writes its thumbnails: RGBA 8-bit, pHYs, image data in 8 KiB chunks. */
    fun png(rgba: ByteArray, width: Int, height: Int): ByteArray {
        val raw = ByteWriter(rgba.size + height)
        for (y in 0 until height) {
            raw.write(0) // no filter
            raw.write(rgba, y * width * CHANNELS, width * CHANNELS)
        }
        val z = Codecs.deflate(raw.toByteArray(), ZLIB_LEVEL)
        val data = ByteWriter()
        data.write(PNG_SIGNATURE)
        chunk(data, "IHDR") {
            writeInt(width)
            writeInt(height)
            write(RGBA_8_BIT)
        }
        chunk(data, "pHYs") {
            writeInt(PIXELS_PER_METRE)
            writeInt(PIXELS_PER_METRE)
            write(1) // per metre
        }
        for (i in z.indices step IDAT_BYTES) chunk(data, "IDAT") { write(z, i, minOf(IDAT_BYTES, z.size - i)) }
        chunk(data, "IEND") {}
        return data.toByteArray()
    }

    private fun chunk(out: ByteWriter, type: String, body: ByteWriter.() -> Unit) {
        chunk(out, type, ByteWriter().apply(body).toByteArray())
    }

    private fun chunk(out: ByteWriter, type: String, body: ByteArray) {
        val kind = latin1(type)
        out.writeInt(body.size)
        out.write(kind)
        out.write(body)
        out.writeInt(crc32(kind, body))
    }

    private const val LONG_SIDE = 512
    private const val CHANNELS = 4
    private const val ALPHA = 3
    private const val ZLIB_LEVEL = 6
    private const val IDAT_BYTES = 8192
    private const val PIXELS_PER_METRE = 3780
    private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10)

    // 8 bits a channel, RGBA, deflate, no filtering choices, not interlaced.
    private val RGBA_8_BIT = byteArrayOf(8, 6, 0, 0, 0)
}
