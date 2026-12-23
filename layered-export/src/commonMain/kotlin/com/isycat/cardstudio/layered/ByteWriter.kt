@file:Suppress("MagicNumber") // The places of a value's bytes.

package com.isycat.cardstudio.layered

/**
 * A growing array of bytes, written at the end: what the writers build their files in. [write] takes an int's low 8
 * bits, and [writeShort] and [writeInt] are big-endian, as Java's streams write them.
 */
internal class ByteWriter(capacity: Int = INITIAL) {
    private var bytes = ByteArray(maxOf(capacity, INITIAL))

    var size = 0
        private set

    fun write(b: Int) {
        room(1)
        bytes[size++] = b.toByte()
    }

    fun write(b: ByteArray, from: Int = 0, length: Int = b.size - from) {
        room(length)
        b.copyInto(bytes, size, from, from + length)
        size += length
    }

    /** What [other] holds, after what this does. */
    fun write(other: ByteWriter) = write(other.bytes, 0, other.size)

    fun writeShort(v: Int) {
        write(v ushr BYTE)
        write(v)
    }

    fun writeInt(v: Int) {
        write(v ushr (3 * BYTE))
        write(v ushr (2 * BYTE))
        write(v ushr BYTE)
        write(v)
    }

    /** Each of [s]'s characters as its low 8 bits. */
    fun writeBytes(s: String) = s.forEach { write(it.code) }

    fun reset() {
        size = 0
    }

    fun toByteArray(): ByteArray = bytes.copyOf(size)

    private fun room(n: Int) {
        if (size + n <= bytes.size) return
        var capacity = bytes.size.toLong()
        while (capacity < size.toLong() + n) capacity *= 2
        bytes = bytes.copyOf(minOf(capacity, Int.MAX_VALUE.toLong()).toInt())
    }

    private companion object {
        const val INITIAL = 32
        const val BYTE = 8
    }
}

/** The byte at [at], 0 to 255. */
internal fun ByteArray.u8(at: Int): Int = this[at].toInt() and BYTE_MASK

/** The little-endian 16, 32 and 64-bit values at [at], and floats and doubles stored the same way. */
internal fun ByteArray.leShort(at: Int): Short = (u8(at) or (u8(at + 1) shl BYTE_BITS)).toShort()

internal fun ByteArray.leInt(at: Int): Int =
    u8(at) or (u8(at + 1) shl BYTE_BITS) or (u8(at + 2) shl (2 * BYTE_BITS)) or (u8(at + 3) shl (3 * BYTE_BITS))

internal fun ByteArray.leLong(at: Int): Long = (leInt(at).toLong() and INT_MASK) or (leInt(at + Int.SIZE_BYTES).toLong() shl Int.SIZE_BITS)

internal fun ByteArray.leFloat(at: Int): Float = Float.fromBits(leInt(at))

internal fun ByteArray.leDouble(at: Int): Double = Double.fromBits(leLong(at))

/** [s] in ISO 8859-1, as Java encodes it: each character it hasn't (a pair of surrogates counting as one) as '?'. */
internal fun latin1(s: String): ByteArray {
    val out = ByteWriter(s.length)
    var i = 0
    while (i < s.length) {
        val c = s[i]
        val pair = c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()
        out.write(if (!pair && c.code <= BYTE_MASK) c.code else UNMAPPABLE)
        i += if (pair) 2 else 1
    }
    return out.toByteArray()
}

/** [length] bytes of this from [at], read as ISO 8859-1. */
internal fun ByteArray.latin1(at: Int, length: Int): String = buildString(length) {
    for (i in at until at + length) append(u8(i).toChar())
}

/** [s] in UTF-16, big-endian, as Java encodes it: a lone surrogate as the replacement character. */
internal fun utf16be(s: String): ByteArray {
    val out = ByteWriter(2 * s.length)
    s.forEachIndexed { i, c ->
        val lone = (c.isHighSurrogate() && s.getOrNull(i + 1)?.isLowSurrogate() != true) ||
            (c.isLowSurrogate() && s.getOrNull(i - 1)?.isHighSurrogate() != true)
        out.writeShort(if (lone) REPLACEMENT else c.code)
    }
    return out.toByteArray()
}

/** [code] as `0x` and two hex digits (more when it needs them), as `"0x%02x".format(code)` writes it. */
internal fun hex2(code: Int): String = "0x" + code.toString(HEX).padStart(2, '0')

private const val BYTE_MASK = 0xFF
private const val BYTE_BITS = 8
private const val INT_MASK = 0xFFFFFFFFL
private const val UNMAPPABLE = '?'.code
private const val REPLACEMENT = 0xFFFD
private const val HEX = 16
