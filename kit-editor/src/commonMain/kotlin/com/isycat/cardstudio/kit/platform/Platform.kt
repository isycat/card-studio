package com.isycat.cardstudio.kit.platform

import kotlinx.coroutines.CoroutineDispatcher
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.time.Clock

/** Where blocking work goes (reading files, fetching pictures): the computer's IO threads, the browser's one thread. */
expect val ioDispatcher: CoroutineDispatcher

/** What [url] answers, or fails with why. */
expect suspend fun fetchBytes(url: String): ByteArray

/** Milliseconds since 1970, as the system clock has it. */
fun currentTimeMillis(): Long = Clock.System.now().toEpochMilliseconds()

/** [value] rounded half up to at most [decimals] places, without trailing zeros or an exponent: `2.5`, `-3`, `0.125`. */
fun plainNumber(value: Double, decimals: Int): String {
    val scale = TEN.pow(decimals)
    val scaled = (abs(value) * scale).roundToLong()
    val sign = if (value < 0 && scaled != 0L) "-" else ""
    val fraction = (scaled % scale.toLong()).toString().padStart(decimals, '0').trimEnd('0')
    return sign + scaled / scale.toLong() + if (fraction.isEmpty()) "" else ".$fraction"
}

private const val TEN = 10.0
