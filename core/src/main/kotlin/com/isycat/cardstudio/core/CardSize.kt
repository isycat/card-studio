package com.isycat.cardstudio.core

/** A card image's size in pixels, or the size of the slot each card gets on the sheet. */
data class CardSize(val widthPx: Int, val heightPx: Int) {
    init {
        require(widthPx > 0 && heightPx > 0) { "Card size must be positive, was ${widthPx}x$heightPx px" }
    }

    val widthMm: Double get() = Units.pxToMm(widthPx)
    val heightMm: Double get() = Units.pxToMm(heightPx)

    companion object {
        /** A standard card's size: Pokémon, Magic and Riftbound cards are all 63 × 88 mm. */
        const val STANDARD_WIDTH_MM = 63.0
        const val STANDARD_HEIGHT_MM = 88.0

        /** A standard card ([STANDARD_WIDTH_MM] × [STANDARD_HEIGHT_MM]) at the print scale, used before any card is added. */
        val REFERENCE = CardSize(Units.mmToPxRounded(STANDARD_WIDTH_MM), Units.mmToPxRounded(STANDARD_HEIGHT_MM))

        /**
         * The slot every card gets on a sheet: as wide as the widest of [sizes] and as tall as the tallest, so cards of
         * any size fit and smaller ones are centred in theirs. Null when there are none.
         */
        fun slot(sizes: Iterable<CardSize>): CardSize? {
            val all = sizes.toList()
            if (all.isEmpty()) return null
            return CardSize(all.maxOf { it.widthPx }, all.maxOf { it.heightPx })
        }
    }
}
