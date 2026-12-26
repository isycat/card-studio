package com.isycat.cardstudio.layered

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.posix.localtime
import platform.posix.strftime
import platform.posix.time
import platform.posix.time_tVar
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

internal actual fun crc32(vararg parts: ByteArray): Int = Crc32.of(*parts)

@OptIn(ExperimentalForeignApi::class)
internal actual fun nowSeconds(): Long = time(null).convert()

@OptIn(ExperimentalUuidApi::class)
internal actual fun newDocumentId(): String = Uuid.random().toString().uppercase()

@OptIn(ExperimentalForeignApi::class)
internal actual fun localStamp(seconds: Long): String = memScoped {
    val at = alloc<time_tVar>()
    at.value = seconds.convert()
    val text = ByteArray(STAMP_ROOM)
    text.usePinned { strftime(it.addressOf(0), STAMP_ROOM.convert(), "%Y-%m-%dT%H:%M:%S%z", localtime(at.ptr)) }
    text.decodeToString(endIndex = text.indexOf(0))
}

// The objects kept in these are equal only to themselves, as in the browser's.
internal actual fun <T> identitySet(): MutableSet<T> = HashSet()

internal actual fun <K, V> identityMap(): MutableMap<K, V> = HashMap()

private const val STAMP_ROOM = 64
