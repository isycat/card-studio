package com.isycat.cardstudio.kit.platform

/** This year, by the system's clock and time zone: what a card's copyright line prints. */
expect fun currentYear(): Int

/** [degrees] in radians, worked out as the desktop's java.lang.Math.toRadians does. */
expect fun toRadians(degrees: Double): Double
