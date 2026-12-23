package com.isycat.cardstudio.layered

/** CRC-32 as zip files and PNGs have it (polynomial 0xEDB88320, reflected), for a platform without its own. */
internal object Crc32 {
    private val TABLE = IntArray(TABLE_SIZE) { n ->
        var c = n
        repeat(BITS) { c = if (c and 1 != 0) POLYNOMIAL xor (c ushr 1) else c ushr 1 }
        c
    }

    fun of(vararg parts: ByteArray): Int {
        var c = -1
        for (part in parts) {
            for (b in part) c = TABLE[(c xor b.toInt()) and BYTE_MASK] xor (c ushr BITS)
        }
        return c.inv()
    }

    private const val TABLE_SIZE = 256
    private const val BITS = 8
    private const val BYTE_MASK = 0xFF
    private const val POLYNOMIAL = 0xEDB88320.toInt()
}
