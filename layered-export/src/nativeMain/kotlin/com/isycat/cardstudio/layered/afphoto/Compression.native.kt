package com.isycat.cardstudio.layered.afphoto

internal actual object Compression {
    actual fun zstd(raw: ByteArray): ByteArray = SimpleZstd.encode(raw)

    actual fun unzstd(stored: ByteArray, size: Int): ByteArray = SimpleZstd.decode(stored, size)

    actual fun zlib(raw: ByteArray, level: Int): ByteArray = PlainZlib.encode(raw)

    actual fun unzlib(stored: ByteArray, size: Int): ByteArray = PlainZlib.decode(stored, size)
}
