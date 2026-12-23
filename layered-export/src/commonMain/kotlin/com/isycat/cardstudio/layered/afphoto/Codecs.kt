package com.isycat.cardstudio.layered.afphoto

import com.isycat.cardstudio.layered.hex2

/**
 * An archive entry's compression byte: the low two bits the method (0 stored, 1 zlib, 2 Zstandard), the high bits a
 * byte predictor applied before it (0x40: each byte the difference from the one before, as 8-bit tiles are kept).
 */
internal object Codecs {
    /** 8-bit tiles: Zstandard over byte differences. */
    const val TILE = 0x42

    /** The object stream: Zstandard alone. */
    const val DOCUMENT = 0x02

    /** The bytes to store for [data]. */
    fun encode(data: ByteArray, comp: Int): ByteArray = compress(predict(data, comp), comp)

    /** An entry's data from its [stored] bytes, [size] bytes long. */
    fun decode(stored: ByteArray, comp: Int, size: Int): ByteArray = unpredict(decompress(stored, comp, size), comp)

    private fun predict(data: ByteArray, comp: Int): ByteArray = when (comp and PREDICTOR) {
        0 -> data
        BYTE_DELTAS -> ByteArray(data.size) { i -> if (i == 0) data[0] else (data[i] - data[i - 1]).toByte() }
        else -> throw AfphotoFormatException("Unknown predictor ${hex2(comp)}")
    }

    private fun unpredict(data: ByteArray, comp: Int): ByteArray = when (comp and PREDICTOR) {
        0 -> data
        BYTE_DELTAS -> data.copyOf().also { out -> for (i in 1 until out.size) out[i] = (out[i] + out[i - 1]).toByte() }
        else -> throw AfphotoFormatException("Unknown predictor ${hex2(comp)}")
    }

    private fun compress(raw: ByteArray, comp: Int): ByteArray = when (comp and METHOD) {
        STORED -> raw
        ZLIB -> deflate(raw)
        ZSTD -> Compression.zstd(raw)
        else -> throw AfphotoFormatException("Unknown compression ${hex2(comp)}")
    }

    private fun decompress(stored: ByteArray, comp: Int, size: Int): ByteArray = when (comp and METHOD) {
        STORED -> stored
        ZLIB -> Compression.unzlib(stored, size)
        ZSTD -> Compression.unzstd(stored, size)
        else -> throw AfphotoFormatException("Unknown compression ${hex2(comp)}")
    }

    /** [raw] in zlib. */
    fun deflate(raw: ByteArray, level: Int = DEFAULT_LEVEL): ByteArray = Compression.zlib(raw, level)

    private const val METHOD = 0x03
    private const val PREDICTOR = 0xC0
    private const val STORED = 0
    private const val ZLIB = 1
    private const val ZSTD = 2
    private const val BYTE_DELTAS = 0x40
}

/** A file this reader doesn't understand, or one the writer would get wrong. */
class AfphotoFormatException(message: String) : IllegalStateException(message)

/** Fails with [message] unless [ok]. */
internal inline fun formatCheck(ok: Boolean, message: () -> String) {
    if (!ok) throw AfphotoFormatException(message())
}
