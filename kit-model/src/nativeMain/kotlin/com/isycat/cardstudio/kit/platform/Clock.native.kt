package com.isycat.cardstudio.kit.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import platform.posix.localtime
import platform.posix.time
import platform.posix.time_tVar

private const val FIRST_YEAR = 1900

// As java.lang.Math has it: one multiplication by this constant.
private const val DEGREES_TO_RADIANS = 0.017453292519943295

@OptIn(ExperimentalForeignApi::class)
actual fun currentYear(): Int = memScoped {
    val now = alloc<time_tVar>()
    time(now.ptr)
    checkNotNull(localtime(now.ptr)) { "The system doesn't say what the time is" }.pointed.tm_year + FIRST_YEAR
}

actual fun toRadians(degrees: Double): Double = degrees * DEGREES_TO_RADIANS
