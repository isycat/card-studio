@file:Suppress("MagicNumber") // The places of the formats' bit fields, as their specifications give them.

package com.isycat.cardstudio.layered.afphoto

import com.isycat.cardstudio.layered.ByteWriter

/**
 * The compression an archive's entries and a thumbnail's PNG use. On the desktop, Java's zlib and a pure-Java
 * Zstandard; in the browser, which has neither, [SimpleZstd] and [PlainZlib].
 */
internal expect object Compression {
    /** [raw] as Affinity writes Zstandard: frames of 512 KiB at most, with no content size and no checksum. */
    fun zstd(raw: ByteArray): ByteArray

    /** The [size] bytes Zstandard [stored] holds. */
    fun unzstd(stored: ByteArray, size: Int): ByteArray

    /** [raw] in zlib, at [level] (0 to 9, or -1 for zlib's default). */
    fun zlib(raw: ByteArray, level: Int): ByteArray

    /** The [size] bytes zlib [stored] holds. */
    fun unzlib(stored: ByteArray, size: Int): ByteArray
}

/** Zlib's default level. */
internal const val DEFAULT_LEVEL = -1

/** Affinity's Zstandard window: 512 KiB, and so the most a frame holds. */
internal const val ZSTD_WINDOW = 1 shl 19

/** Zlib made only of stored blocks, which every zlib reader takes: bigger than compressed, but quick and small to write. */
internal object PlainZlib {
    fun encode(raw: ByteArray): ByteArray {
        val out = ByteWriter(raw.size + raw.size / BLOCK * BLOCK_HEADER + BLOCK_HEADER + 6)
        out.write(CMF)
        out.write(FLG)
        var offset = 0
        do {
            val length = minOf(BLOCK, raw.size - offset)
            out.write(if (offset + length == raw.size) 1 else 0) // BFINAL, and BTYPE 00: stored
            out.write(length)
            out.write(length ushr 8)
            out.write(length.inv())
            out.write(length.inv() ushr 8)
            out.write(raw, offset, length)
            offset += length
        } while (offset < raw.size)
        out.writeInt(adler32(raw))
        return out.toByteArray()
    }

    /** What zlib of stored blocks holds; compressed blocks aren't read here. */
    fun decode(stored: ByteArray, size: Int): ByteArray {
        val out = ByteWriter(size)
        var p = 2
        do {
            val head = stored[p].toInt()
            formatCheck(head and BLOCK_TYPE_BITS == 0) { "Compressed zlib blocks aren't read here" }
            val length = (stored[p + 1].toInt() and BYTE_MASK) or ((stored[p + 2].toInt() and BYTE_MASK) shl 8)
            out.write(stored, p + BLOCK_HEADER, length)
            p += BLOCK_HEADER + length
        } while (head and 1 == 0)
        return out.toByteArray()
    }

    fun adler32(bytes: ByteArray): Int {
        var a = 1
        var b = 0
        for (byte in bytes) {
            a = (a + (byte.toInt() and BYTE_MASK)) % ADLER
            b = (b + a) % ADLER
        }
        return (b shl 16) or a
    }

    private const val CMF = 0x78 // deflate, a 32 KiB window
    private const val FLG = 0x01 // the fastest level, no dictionary, and CMF * 256 + FLG a multiple of 31
    private const val BLOCK = 0xFFFF
    private const val BLOCK_HEADER = 5
    private const val BLOCK_TYPE_BITS = 6
    private const val BYTE_MASK = 0xFF
    private const val ADLER = 65521
}
