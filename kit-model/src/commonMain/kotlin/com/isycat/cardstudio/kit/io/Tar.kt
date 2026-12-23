package com.isycat.cardstudio.kit.io

/** Reads a tar archive (ustar), as a [Basics] bundle is once it's unzipped. */
object Tar {
    private const val BLOCK = 512
    private const val NAME = 100
    private const val SIZE_AT = 124
    private const val SIZE = 12
    private const val TYPE_AT = 156
    private const val PREFIX_AT = 345
    private const val PREFIX = 155
    private const val OCTAL = 8

    /** The files in [tar] with their paths, each read when the sequence gets to it. */
    fun files(tar: ByteArray): Sequence<Pair<String, ByteArray>> = sequence {
        var at = 0
        while (at + BLOCK <= tar.size && tar[at] != 0.toByte()) {
            val size = text(tar, at + SIZE_AT, SIZE).trim().toInt(OCTAL)
            val from = at + BLOCK
            require(from + size <= tar.size) { "The archive ends in the middle of a file" }
            val type = tar[at + TYPE_AT].toInt().toChar()
            if (type == '0' || type == '\u0000') {
                val prefix = text(tar, at + PREFIX_AT, PREFIX)
                val name = text(tar, at, NAME)
                yield((if (prefix.isEmpty()) name else "$prefix/$name") to tar.copyOfRange(from, from + size))
            }
            at = from + (size + BLOCK - 1) / BLOCK * BLOCK
        }
    }

    private fun text(tar: ByteArray, at: Int, length: Int): String {
        val end = (at until at + length).firstOrNull { tar[it] == 0.toByte() } ?: (at + length)
        return tar.decodeToString(at, end)
    }
}
