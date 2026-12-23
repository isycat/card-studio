package com.isycat.cardstudio.kit.text

/*
 * Code points, as Java's String.codePoints and Character.toChars count them: a surrogate pair is one, and a surrogate
 * on its own is one as well.
 */

/** [this]'s code points, in order. */
fun String.codePointList(): List<Int> {
    val out = ArrayList<Int>(length)
    var i = 0
    while (i < length) {
        val high = this[i]
        if (high.isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate()) {
            out += ((high.code - HIGH_START) shl SURROGATE_BITS) + (this[i + 1].code - LOW_START) + SUPPLEMENTARY_START
            i += 2
        } else {
            out += high.code
            i++
        }
    }
    return out
}

/** How many code points [this] has. */
fun String.codePointCount(): Int = codePointList().size

/** The code point [codePoint] as a string: one character, or a surrogate pair. Fails, as Java does, for no code point. */
fun codePointString(codePoint: Int): String {
    require(codePoint in 0..MAX_CODE_POINT) { "Not a valid Unicode code point: $codePoint" }
    if (codePoint < SUPPLEMENTARY_START) return codePoint.toChar().toString()
    val offset = codePoint - SUPPLEMENTARY_START
    val high = (HIGH_START + (offset ushr SURROGATE_BITS)).toChar()
    val low = (LOW_START + (offset and SURROGATE_MASK)).toChar()
    return charArrayOf(high, low).concatToString()
}

private const val SUPPLEMENTARY_START = 0x10000
private const val MAX_CODE_POINT = 0x10FFFF
private const val HIGH_START = 0xD800
private const val LOW_START = 0xDC00
private const val SURROGATE_BITS = 10
private const val SURROGATE_MASK = 0x3FF
