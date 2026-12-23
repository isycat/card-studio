package com.isycat.cardstudio.kit.pictures

/**
 * The picture formats every decoder reads into exactly the same pixels, so the browser's decoder can stand in for
 * Skia's ([decodePicture]): PNG at 8 bits a channel or fewer, and lossless WebP, either with no colour profile or gamma
 * of its own (which Skia would honour when drawing). [type] is its media type, and [premultiply] how Skia's decoder for
 * it premultiplies its pixels.
 */
enum class LosslessFormat(val type: String, val premultiply: String) {
    // libpng's pixels premultiplied by Skia's swizzler: round(c × a / 255).
    PNG("image/png", "round"),

    // libwebp premultiplies its own output (WebPApplyAlphaMultiply): (c × a × 32897) >> 23.
    WEBP("image/webp", "webp"),
    ;

    companion object {
        private val PNG_SIGNATURE = byteArrayOf(-119, 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10)
        private const val PNG_BIT_DEPTH = 24
        private const val MAX_BIT_DEPTH = 8
        private val PNG_COLOUR_CHUNKS = setOf("iCCP", "gAMA", "cHRM")

        // A PNG chunk: its length and type, then its data, then a CRC.
        private const val PNG_CHUNK_HEAD = 8
        private const val PNG_CHUNK_TAIL = 4

        // A WebP file: RIFF, its size and WEBP, then chunks of a type, a little-endian length and data padded to even.
        private const val WEBP_FORM = 8
        private const val WEBP_CHUNKS = 12
        private const val WEBP_CHUNK_HEAD = 8
        private const val VP8X_FLAGS = 20
        private const val VP8X_ICC = 0x20
        private const val VP8X_ANIMATION = 0x02
        private const val TYPE = 4
        private const val BYTE = 0xff
        private const val BITS = 8

        /** [bytes]' format, when it's one of these and has nothing Skia would read differently; null otherwise. */
        fun of(bytes: ByteArray): LosslessFormat? = when {
            bytes.size > PNG_BIT_DEPTH && PNG_SIGNATURE.indices.all { bytes[it] == PNG_SIGNATURE[it] } -> PNG.takeIf { plainPng(bytes) }
            bytes.size > VP8X_FLAGS && text(bytes, 0) == "RIFF" && text(bytes, WEBP_FORM) == "WEBP" -> WEBP.takeIf { losslessWebp(bytes) }
            else -> null
        }

        // 8 bits a channel or fewer, and no colour chunk before the pixels.
        private fun plainPng(bytes: ByteArray): Boolean {
            if (bytes[PNG_BIT_DEPTH].toInt() and BYTE > MAX_BIT_DEPTH) return false
            var at = PNG_SIGNATURE.size
            var plain: Boolean? = null
            while (plain == null && at + PNG_CHUNK_HEAD <= bytes.size) {
                val length = number(bytes, at, bigEndian = true)
                val type = text(bytes, at + TYPE)
                plain = when {
                    type == "IDAT" || type == "IEND" -> true
                    type in PNG_COLOUR_CHUNKS || length < 0 -> false
                    else -> null
                }
                at += PNG_CHUNK_HEAD + length + PNG_CHUNK_TAIL
            }
            return plain == true
        }

        // A lone VP8L image, or an extended one with neither a colour profile nor animation whose image is VP8L.
        private fun losslessWebp(bytes: ByteArray): Boolean = when (text(bytes, WEBP_CHUNKS)) {
            "VP8L" -> true
            "VP8X" -> bytes[VP8X_FLAGS].toInt() and (VP8X_ICC or VP8X_ANIMATION) == 0 && imageChunk(bytes) == "VP8L"
            else -> false
        }

        // The type of the first image chunk (VP8L, or VP8 for a lossy one) in an extended WebP.
        private fun imageChunk(bytes: ByteArray): String? {
            var at = WEBP_CHUNKS
            while (at + WEBP_CHUNK_HEAD <= bytes.size) {
                val type = text(bytes, at)
                if (type == "VP8L" || type == "VP8 ") return type
                val length = number(bytes, at + TYPE, bigEndian = false)
                if (length < 0) return null
                at += WEBP_CHUNK_HEAD + length + (length and 1)
            }
            return null
        }

        private fun text(bytes: ByteArray, at: Int): String =
            if (at + TYPE > bytes.size) "" else (at until at + TYPE).map { bytes[it].toInt().toChar() }.joinToString("")

        private fun number(bytes: ByteArray, at: Int, bigEndian: Boolean): Int = (0 until TYPE).fold(0) { n, i ->
            (n shl BITS) or (bytes[if (bigEndian) at + i else at + TYPE - 1 - i].toInt() and BYTE)
        }
    }
}
