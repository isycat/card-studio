package com.isycat.cardstudio.kit.platform

import java.time.Year

actual fun currentYear(): Int = Year.now().value

actual fun toRadians(degrees: Double): Double = Math.toRadians(degrees)
