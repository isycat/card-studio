@file:OptIn(ExperimentalWasmJsInterop::class)

package com.isycat.cardstudio.kit.platform

import kotlin.math.PI

actual fun currentYear(): Int = fullYear()

private fun fullYear(): Int = js("new Date().getFullYear()")

private const val HALF_TURN = 180.0

actual fun toRadians(degrees: Double): Double = degrees / HALF_TURN * PI
