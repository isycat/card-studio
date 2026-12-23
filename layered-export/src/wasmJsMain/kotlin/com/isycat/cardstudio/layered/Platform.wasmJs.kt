package com.isycat.cardstudio.layered

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

internal actual fun crc32(vararg parts: ByteArray): Int = Crc32.of(*parts)

internal actual fun nowSeconds(): Long = (jsNowMillis() / MILLIS).toLong()

@OptIn(ExperimentalUuidApi::class)
internal actual fun newDocumentId(): String = Uuid.random().toString().uppercase()

internal actual fun localStamp(seconds: Long): String = jsLocalStamp(seconds.toDouble())

// The objects kept in these (the archive's records, the object stream's objects) are equal only to themselves, so the
// browser's own set and map, which have no identity-only kind, tell them apart the same way.
internal actual fun <T> identitySet(): MutableSet<T> = HashSet()

internal actual fun <K, V> identityMap(): MutableMap<K, V> = HashMap()

private const val MILLIS = 1000.0

@OptIn(ExperimentalWasmJsInterop::class)
private fun jsNowMillis(): Double = js("Date.now()")

@OptIn(ExperimentalWasmJsInterop::class)
@Suppress("UnusedParameter") // The JavaScript reads it.
private fun jsLocalStamp(seconds: Double): String = js(
    """{
        const d = new Date(seconds * 1000);
        const two = (n) => String(n).padStart(2, '0');
        const offset = -d.getTimezoneOffset();
        const abs = Math.abs(offset);
        return d.getFullYear() + '-' + two(d.getMonth() + 1) + '-' + two(d.getDate()) + 'T' + two(d.getHours()) + ':' +
            two(d.getMinutes()) + ':' + two(d.getSeconds()) + (offset < 0 ? '-' : '+') + two(Math.floor(abs / 60)) + two(abs % 60);
    }""",
)
