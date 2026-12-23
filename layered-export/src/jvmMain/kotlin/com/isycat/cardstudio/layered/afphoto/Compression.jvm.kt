package com.isycat.cardstudio.layered.afphoto

import io.airlift.compress.zstd.ZstdCompressor
import io.airlift.compress.zstd.ZstdDecompressor
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.Inflater

internal actual object Compression {
    /** Each frame holds 512 KiB at most, so nothing in it looks further back than the window its header declares. */
    actual fun zstd(raw: ByteArray): ByteArray {
        val compressor = ZstdCompressor()
        val out = ByteArrayOutputStream(raw.size / 2 + BUFFER_SLACK)
        val buffer = ByteArray(compressor.maxCompressedLength(minOf(raw.size, ZSTD_WINDOW)))
        var offset = 0
        do {
            val length = minOf(ZSTD_WINDOW, raw.size - offset)
            val input = if (offset == 0 && length == raw.size) raw else raw.copyOfRange(offset, offset + length)
            val n = compressor.compress(input, 0, length, buffer, 0, buffer.size)
            streamed(buffer, n, out)
            offset += length
        } while (offset < raw.size)
        return out.toByteArray()
    }

    actual fun unzstd(stored: ByteArray, size: Int): ByteArray {
        val out = ByteArray(size)
        val n = ZstdDecompressor().decompress(stored, 0, stored.size, out, 0, size)
        return out.copyOf(n)
    }

    actual fun zlib(raw: ByteArray, level: Int): ByteArray {
        val deflater = Deflater(level)
        try {
            deflater.setInput(raw)
            deflater.finish()
            val out = ByteArrayOutputStream(raw.size / 2 + BUFFER_SLACK)
            val buffer = ByteArray(BUFFER)
            while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
            return out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    actual fun unzlib(stored: ByteArray, size: Int): ByteArray {
        val inflater = Inflater()
        try {
            inflater.setInput(stored)
            val out = ByteArray(size)
            var n = 0
            while (n < size && !inflater.finished() && !inflater.needsInput()) n += inflater.inflate(out, n, size - n)
            return out.copyOf(n)
        } finally {
            inflater.end()
        }
    }

    /** The frame in [frame]'s first [length] bytes, its header rewritten without a content size or checksum. */
    private fun streamed(frame: ByteArray, length: Int, out: ByteArrayOutputStream) {
        val descriptor = frame[MAGIC_BYTES].toInt() and 0xFF
        val singleSegment = descriptor and SINGLE_SEGMENT != 0
        val checksum = descriptor and CHECKSUM != 0
        val dictionaryBytes = DICTIONARY_BYTES[descriptor and DICTIONARY]
        val sizeBytes = when (descriptor ushr SIZE_SHIFT) {
            0 -> if (singleSegment) 1 else 0
            1 -> 2
            2 -> 4
            else -> 8
        }
        val headerEnd = MAGIC_BYTES + 1 + (if (singleSegment) 0 else 1) + dictionaryBytes + sizeBytes
        out.write(frame, 0, MAGIC_BYTES)
        out.write(0) // no content size, not a single segment, no checksum, no dictionary
        out.write(WINDOW_DESCRIPTOR)
        out.write(frame, headerEnd, length - (if (checksum) CHECKSUM_BYTES else 0) - headerEnd)
    }

    private const val BUFFER = 1 shl 16
    private const val BUFFER_SLACK = 64
    private const val WINDOW_DESCRIPTOR = (19 - 10) shl 3 // 2^(10 + exponent), no mantissa
    private const val MAGIC_BYTES = 4
    private const val CHECKSUM_BYTES = 4
    private const val SINGLE_SEGMENT = 0x20
    private const val CHECKSUM = 0x04
    private const val DICTIONARY = 0x03
    private const val SIZE_SHIFT = 6
    private val DICTIONARY_BYTES = intArrayOf(0, 1, 2, 4)
}
