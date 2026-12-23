package com.isycat.cardstudio.core

import kotlinx.serialization.Serializable

/** What the spacing values measure. */
enum class SpacingMode {
    /** The gap between neighbouring cards. */
    BETWEEN,

    /** The period: from one card's edge to the same edge of the next card, i.e. the card's size plus the gap. */
    PERIOD,
}

/**
 * How far apart cards are, across the page ([xMm]) and down it ([yMm]), measured as [mode] says. Cards overlap when a
 * period is smaller than the card, or a gap is negative; the layout only refuses a period under [MIN_PERIOD_MM].
 */
data class Spacing(val xMm: Double, val yMm: Double, val mode: SpacingMode) {
    init {
        require(xMm.isFinite() && yMm.isFinite()) { "Spacing must be a number, was $xMm × $yMm mm" }
    }

    /** The gap left between neighbouring [card]s across the page; negative when a period is smaller than the card. */
    fun gapXMm(card: CardSize): Double = if (mode == SpacingMode.PERIOD) xMm - card.widthMm else xMm

    /** The gap left between neighbouring [card]s down the page; negative when a period is smaller than the card. */
    fun gapYMm(card: CardSize): Double = if (mode == SpacingMode.PERIOD) yMm - card.heightMm else yMm

    /** The same layout of [card]s with its values measured as [target] instead. */
    fun convertedTo(target: SpacingMode, card: CardSize): Spacing {
        if (target == mode) return this
        val gapX = gapXMm(card)
        val gapY = gapYMm(card)
        return when (target) {
            SpacingMode.BETWEEN -> Spacing(gapX, gapY, target)
            SpacingMode.PERIOD -> Spacing(card.widthMm + gapX, card.heightMm + gapY, target)
        }
    }

    companion object {
        const val DEFAULT_GAP_MM = 3.0

        /** The closest cards may sit, edge to same edge; any closer and they'd all but stack. */
        const val MIN_PERIOD_MM = 0.1

        /** A gap of [mm] between cards both ways. */
        fun gap(mm: Double) = Spacing(mm, mm, SpacingMode.BETWEEN)

        /** Period spacing leaving a 3 mm gap between standard 63 × 88 mm cards: 66 × 91 mm. */
        val DEFAULT: Spacing =
            Spacing(CardSize.STANDARD_WIDTH_MM + DEFAULT_GAP_MM, CardSize.STANDARD_HEIGHT_MM + DEFAULT_GAP_MM, SpacingMode.PERIOD)
    }
}

/** Where the block of cards sits along one edge of the page. */
enum class AxisAnchor { START, CENTER, END }

/** Where the block of cards sits on the page: flush to an edge or centred, across and down. */
@Serializable
data class Anchor(val horizontal: AxisAnchor = AxisAnchor.CENTER, val vertical: AxisAnchor = AxisAnchor.CENTER) {
    companion object {
        val DEFAULT = Anchor()
    }
}
