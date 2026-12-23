package com.isycat.cardstudio.core

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/**
 * Filling the gaps: each card's edge pixels are stretched out into the gaps around it until they meet the neighbouring
 * card's halfway, and [marginMm] out past the edges that have no neighbour, so a cut that's a little off the line still
 * lands on the card's own colours rather than bare paper.
 */
@Serializable
data class Fill(val marginMm: Double = DEFAULT_MARGIN_MM) {
    init {
        require(marginMm.isFinite() && marginMm >= 0) { "The fill margin must be 0 mm or more, was $marginMm" }
    }

    companion object {
        const val DEFAULT_MARGIN_MM = 1.0
    }
}

/** How far, in sheet pixels, a card's edges are stretched out past it on each side. */
data class Bleed(val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0) {
    companion object {
        val NONE = Bleed()
    }
}

/**
 * A card as the sheet prints it: at [size], which is its largest image's size ([natural]) unless another size was
 * forced on it, with every image scaled by the same amount.
 */
data class SheetCard(val size: CardSize, val natural: CardSize = size) {
    /** The size an image of [image]'s size prints at on this card. */
    fun scaled(image: CardSize): CardSize = if (size == natural) {
        image
    } else {
        CardSize(
            (image.widthPx.toDouble() * size.widthPx / natural.widthPx).roundToInt().coerceAtLeast(1),
            (image.heightPx.toDouble() * size.heightPx / natural.heightPx).roundToInt().coerceAtLeast(1),
        )
    }
}

/** Where a card prints on its page, in sheet pixels (centred in its slot), and how far its edges are filled out. */
data class CardArea(val cardIndex: Int, val left: Int, val top: Int, val width: Int, val height: Int, val bleed: Bleed) {
    val right: Int get() = left + width
    val bottom: Int get() = top + height
}

/**
 * Where each card placed on [page] prints, given each card's [cards] entry (by card index; a card without one is left
 * out), and with [fill], how far its edges stretch: halfway into the gap to each neighbour (not at all where cards
 * touch or overlap) and the fill's margin where there's no neighbour, never past the page.
 */
fun Layout.areas(cards: List<SheetCard?>, page: Int, fill: Fill? = null): List<CardArea> {
    val onPage = placements.filter { it.page == page }
    val cells =
        onPage.mapNotNull { placement ->
            val card = cards.getOrNull(placement.cardIndex) ?: return@mapNotNull null
            val index = placement.cardIndex % perPage
            val area =
                CardArea(
                    placement.cardIndex,
                    imageX(placement, card.size.widthPx),
                    imageY(placement, card.size.heightPx),
                    card.size.widthPx,
                    card.size.heightPx,
                    Bleed.NONE,
                )
            (index % columns to index / columns) to area
        }.toMap()
    if (fill == null) return cells.values.toList()
    val margin = Units.mmToPxRounded(fill.marginMm)
    return cells.map { (cell, area) ->
        val (column, row) = cell

        // Each pair of neighbours splits the gap between them: the left or upper card takes the smaller half.
        fun toward(next: CardArea?, gap: (CardArea) -> Int, firstHalf: Boolean): Int {
            next ?: return margin
            val space = gap(next).coerceAtLeast(0)
            return if (firstHalf) space / 2 else space - space / 2
        }
        val bleed =
            Bleed(
                left = toward(cells[column - 1 to row], { area.left - it.right }, firstHalf = false).coerceAtMost(area.left),
                top = toward(cells[column to row - 1], { area.top - it.bottom }, firstHalf = false).coerceAtMost(area.top),
                right = toward(cells[column + 1 to row], {
                    it.left - area.right
                }, firstHalf = true).coerceAtMost(frame.widthPx - area.right),
                bottom = toward(cells[column to row + 1], {
                    it.top - area.bottom
                }, firstHalf = true).coerceAtMost(frame.heightPx - area.bottom),
            )
        area.copy(bleed = bleed)
    }
}
