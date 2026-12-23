package com.isycat.cardstudio.core

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.roundToInt

/** Physical scale of card artwork: a 4000px edge prints at 89.9mm. */
object Units {
    const val REFERENCE_PX = 4000.0
    const val REFERENCE_MM = 89.9
    const val PX_PER_MM = REFERENCE_PX / REFERENCE_MM
    const val MM_PER_INCH = 25.4
    const val DPI = PX_PER_MM * MM_PER_INCH

    fun pxToMm(px: Number): Double = px.toDouble() / PX_PER_MM

    fun mmToPx(mm: Double): Double = mm * PX_PER_MM

    fun mmToPxRounded(mm: Double): Int = mmToPx(mm).roundToInt()

    /**
     * [px] in mm with as few decimals (up to two) as still come back to [px]: a card set to 50 mm is 2225 px, which
     * reads back as 50 rather than 50.01.
     */
    fun simplestMm(px: Int): Double {
        val exact = pxToMm(px)
        return (0..2).asSequence()
            .map { decimals -> BigDecimal(exact).setScale(decimals, RoundingMode.HALF_UP).toDouble() }
            .firstOrNull { mmToPxRounded(it) == px } ?: exact
    }
}
