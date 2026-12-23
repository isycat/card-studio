package com.isycat.cardstudio.layered

/** The CRC-32 of [parts], one after another, as zip files and PNGs check their data. */
internal expect fun crc32(vararg parts: ByteArray): Int

/** The time now, in whole seconds since 1970. */
internal expect fun nowSeconds(): Long

/** A new random id for a document, as Affinity writes them: a UUID in capitals. */
internal expect fun newDocumentId(): String

/** [seconds] (since 1970) in the system's time zone, as `2026-10-22T21:30:00+0200`. */
internal expect fun localStamp(seconds: Long): String

/** A set and a map that tell their elements and keys apart by identity alone. */
internal expect fun <T> identitySet(): MutableSet<T>

internal expect fun <K, V> identityMap(): MutableMap<K, V>
