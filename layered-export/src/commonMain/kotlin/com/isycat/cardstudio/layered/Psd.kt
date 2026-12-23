package com.isycat.cardstudio.layered

/**
 * A layered Photoshop file (RGB, 8 bits, RLE compressed) with one pixel layer per [PixelLayer], each cropped to what it
 * covers, and the layers flattened as the file's own picture. Photoshop and Affinity Photo open every layer as a pixel
 * layer of its own. Written from Adobe's file format specification, with no library.
 */
internal object Psd {
    fun encode(width: Int, height: Int, layers: List<PixelLayer>): ByteArray {
        require(width in 1..MAX_SIDE && height in 1..MAX_SIDE) { "A Photoshop file is 1 to $MAX_SIDE pixels a side" }
        val data = ByteWriter()
        data.writeBytes("8BPS")
        data.writeShort(1)
        data.write(ByteArray(RESERVED))
        data.writeShort(CHANNELS)
        data.writeInt(height)
        data.writeInt(width)
        data.writeShort(DEPTH)
        data.writeShort(RGB_MODE)
        data.writeInt(0) // colour mode data
        data.writeInt(0) // image resources
        val layerInfo = layerInfo(layers)
        data.writeInt(Int.SIZE_BYTES + layerInfo.size + Int.SIZE_BYTES) // the layer information, then the global mask
        data.writeInt(layerInfo.size)
        data.write(layerInfo)
        data.writeInt(0) // no global layer mask
        writeFlattened(data, width, height, layers)
        return data.toByteArray()
    }

    /** Every layer's record, then every layer's channels. */
    private fun layerInfo(layers: List<PixelLayer>): ByteArray {
        val channels = ByteWriter()
        val recordData = ByteWriter()
        // Negative: the flattened picture's alpha is its transparency.
        recordData.writeShort(-layers.size)
        for (layer in layers) {
            val box = layer.opaqueBounds() ?: Bounds(0, 0, 0, 0)
            val blobs = LAYER_CHANNELS.map { (id, channel) -> id to channelBlob(layer, box, channel) }
            recordData.writeInt(box.top + layer.y)
            recordData.writeInt(box.left + layer.x)
            recordData.writeInt(box.bottom + layer.y)
            recordData.writeInt(box.right + layer.x)
            recordData.writeShort(blobs.size)
            for ((id, blob) in blobs) {
                recordData.writeShort(id)
                recordData.writeInt(blob.size)
            }
            recordData.writeBytes("8BIMnorm")
            recordData.write(byteArrayOf(OPAQUE, 0, 0, 0)) // opacity, clipping, flags (visible), filler
            val extra = extraData(layer.name)
            recordData.writeInt(extra.size)
            recordData.write(extra)
            blobs.forEach { channels.write(it.second) }
        }
        val info = recordData.toByteArray() + channels.toByteArray()
        return if (info.size % 2 == 0) info else info + 0
    }

    /** One channel of [layer] within [box], RLE compressed: the byte count of each row, then the rows. */
    private fun channelBlob(layer: PixelLayer, box: Bounds, channel: Int): ByteArray {
        val rows = (box.top until box.bottom).map { y ->
            val row = ByteArray(box.width) { i -> layer.rgba[(y * layer.width + box.left + i) * PixelLayer.CHANNELS + channel] }
            PackBits.pack(row)
        }
        val data = ByteWriter()
        data.writeShort(RLE)
        rows.forEach { data.writeShort(it.size) }
        rows.forEach { data.write(it) }
        return data.toByteArray()
    }

    /** No mask, no blending ranges, the name (Pascal, padded to 4), and the name again in UTF-16 ('luni'). */
    private fun extraData(name: String): ByteArray {
        val data = ByteWriter()
        data.writeInt(0)
        data.writeInt(0)
        val latin = latin1(name).take(MAX_PASCAL).toByteArray()
        val pascal = byteArrayOf(latin.size.toByte()) + latin
        data.write(pascal)
        data.write(ByteArray(padding(pascal.size)))
        val utf16 = utf16be(name)
        val body = ByteWriter().apply {
            writeInt(utf16.size / 2)
            write(utf16)
            write(ByteArray(padding(Int.SIZE_BYTES + utf16.size)))
        }.toByteArray()
        data.writeBytes("8BIMluni")
        data.writeInt(body.size)
        data.write(body)
        return data.toByteArray()
    }

    /** The layers flattened (straight RGBA), RLE compressed: every row's byte count, channel by channel, then the rows. */
    private fun writeFlattened(data: ByteWriter, width: Int, height: Int, layers: List<PixelLayer>) {
        val composite = Composite(width, height, layers)
        val scratch = FloatArray(width * PixelLayer.CHANNELS)
        val row = ByteArray(width * PixelLayer.CHANNELS)
        val packed = Array(CHANNELS) { arrayOfNulls<ByteArray>(height) }
        val plane = ByteArray(width)
        for (y in 0 until height) {
            composite.straightRow(y, row, scratch)
            for (c in 0 until CHANNELS) {
                for (x in 0 until width) plane[x] = row[x * PixelLayer.CHANNELS + c]
                packed[c][y] = PackBits.pack(plane)
            }
        }
        data.writeShort(RLE)
        packed.forEach { channel -> channel.forEach { data.writeShort(it!!.size) } }
        packed.forEach { channel -> channel.forEach { data.write(it!!) } }
    }

    /** The zero bytes that bring [size] to a multiple of 4. */
    private fun padding(size: Int) = -size and (ALIGN - 1)

    const val MAX_SIDE = 30000
    private const val RESERVED = 6
    private const val ALIGN = 4
    private const val CHANNELS = 4
    private const val DEPTH = 8
    private const val RGB_MODE = 3
    private const val RLE = 1
    private const val OPAQUE = 255.toByte()
    private const val MAX_PASCAL = 255

    /** Photoshop's channel ids, alpha (-1) first, and where each is in RGBA. */
    private val LAYER_CHANNELS = listOf(-1 to 3, 0 to 0, 1 to 1, 2 to 2)
}

/** PackBits, as Photoshop's RLE: runs of 3 or more repeated bytes as runs, the rest as literals, 128 at most a piece. */
internal object PackBits {
    fun pack(row: ByteArray): ByteArray {
        val out = ByteWriter(row.size + row.size / MAX_PIECE + 1)
        val literal = ByteWriter()
        var start = 0
        while (start < row.size) {
            val value = row[start]
            var end = start + 1
            while (end < row.size && row[end] == value) end++
            if (end - start >= MIN_RUN) {
                flush(literal, out)
                run(value, end - start, out, literal)
            } else {
                repeat(end - start) { literal.write(value.toInt()) }
            }
            start = end
        }
        flush(literal, out)
        return out.toByteArray()
    }

    /** [length] bytes of [value] as runs of 128 at most; a remainder too short for a run is left as a literal. */
    private fun run(value: Byte, length: Int, out: ByteWriter, literal: ByteWriter) {
        var left = length
        while (left >= MIN_RUN) {
            val k = minOf(left, MAX_PIECE)
            out.write(RUN_BASE - k)
            out.write(value.toInt())
            left -= k
        }
        repeat(left) { literal.write(value.toInt()) }
    }

    /** The literal bytes so far, in pieces of 128 at most. */
    private fun flush(literal: ByteWriter, out: ByteWriter) {
        val bytes = literal.toByteArray()
        for (i in bytes.indices step MAX_PIECE) {
            val n = minOf(MAX_PIECE, bytes.size - i)
            out.write(n - 1)
            out.write(bytes, i, n)
        }
        literal.reset()
    }

    private const val MAX_PIECE = 128
    private const val MIN_RUN = 3

    // A run of k bytes is written as 257 - k (-(k - 1) as a signed byte).
    private const val RUN_BASE = 257
}
