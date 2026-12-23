package com.isycat.cardstudio.kit.print

import kotlin.math.roundToInt

/**
 * cardSTUDIO's print scale and a standard card's printed size, for card generators drawing cards at full size: the
 * sheet prints 4000 px as 89.9 mm, and Pokémon, Magic and Riftbound cards are all 63 × 88 mm.
 */
object PrintSize {
    /** Pixels per millimetre as the sheet prints them: 4000 px is 89.9 mm. */
    const val PX_PER_MM: Double = 4000.0 / 89.9

    const val CARD_WIDTH_MM: Double = 63.0
    const val CARD_HEIGHT_MM: Double = 88.0

    /** A standard card's short side at print size: 2803 px. */
    val CARD_WIDTH_PX: Int = px(CARD_WIDTH_MM)

    /** A standard card's long side at print size: 3915 px. */
    val CARD_HEIGHT_PX: Int = px(CARD_HEIGHT_MM)

    /** [mm] in whole pixels at print size. */
    fun px(mm: Double): Int = (mm * PX_PER_MM).roundToInt()

    /** [px] pixels at print size in millimetres. */
    fun mm(px: Int): Double = px / PX_PER_MM
}
