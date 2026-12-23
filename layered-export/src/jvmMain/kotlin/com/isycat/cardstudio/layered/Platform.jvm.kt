package com.isycat.cardstudio.layered

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Collections
import java.util.IdentityHashMap
import java.util.UUID
import java.util.zip.CRC32

internal actual fun crc32(vararg parts: ByteArray): Int = CRC32().also { crc -> parts.forEach(crc::update) }.value.toInt()

internal actual fun nowSeconds(): Long = Instant.now().epochSecond

internal actual fun newDocumentId(): String = UUID.randomUUID().toString().uppercase()

internal actual fun localStamp(seconds: Long): String = STAMP.format(Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()))

internal actual fun <T> identitySet(): MutableSet<T> = Collections.newSetFromMap(IdentityHashMap<T, Boolean>())

internal actual fun <K, V> identityMap(): MutableMap<K, V> = IdentityHashMap()

private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxx")
