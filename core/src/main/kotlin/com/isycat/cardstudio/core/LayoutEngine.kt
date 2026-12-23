package com.isycat.cardstudio.core

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Where a card goes: its grid point, the centre of its slot ([centerXPx], [centerYPx], in sheet pixels, not rounded), and the
 * slot's top-left corner ([xPx], [yPx]). Every card, whatever its size, is centred on the grid point.
 */
data class Placement(val cardIndex: Int, val page: Int, val xPx: Int, val yPx: Int, val centerXPx: Double, val centerYPx: Double)

data class Layout(
    val frame: PageFrame,
    /** The space each card gets: the largest card's size. Smaller images are centred in it. */
    val slot: CardSize,
    val spacing: Spacing,
    val columns: Int,
    val rows: Int,
    val placements: List<Placement>,
    /** Why nothing could be laid out, or null when cards fit. */
    val problem: String? = null,
) {
    val fits: Boolean get() = problem == null && columns > 0 && rows > 0
    val perPage: Int get() = columns * rows
    val pageCount: Int get() = placements.maxOfOrNull { it.page + 1 } ?: 0

    /** The left edge, in sheet px, of an image [widthPx] wide centred on [placement]'s grid point. */
    fun imageX(placement: Placement, widthPx: Int): Int = edge(placement.centerXPx, widthPx)

    /** The top edge, in sheet px, of an image [heightPx] tall centred on [placement]'s grid point. */
    fun imageY(placement: Placement, heightPx: Int): Int = edge(placement.centerYPx, heightPx)
}

/**
 * The first pixel of something [lengthPx] long centred on [centerPx]: the same rounding for every size, so cards of any
 * size are centred on the same point, to within half a pixel.
 */
private fun edge(centerPx: Double, lengthPx: Int): Int = (centerPx - lengthPx / 2.0).roundToInt()

object LayoutEngine {
    /** Lays out [cardCount] cards in a grid of [slot]-sized cells on [frame]; see [Spacing] and [Anchor]. */
    fun layout(
        cardCount: Int,
        slot: CardSize,
        frame: PageFrame,
        spacing: Spacing = Spacing.DEFAULT,
        anchor: Anchor = Anchor.DEFAULT,
    ): Layout {
        require(cardCount >= 0) { "Card count must not be negative" }
        val gapX = spacing.gapXMm(slot)
        val gapY = spacing.gapYMm(slot)
        val problem =
            tooClose(spacing, slot.widthMm + gapX, "across", "width", slot.widthMm)
                ?: tooClose(spacing, slot.heightMm + gapY, "down", "height", slot.heightMm)
        if (problem != null) return Layout(frame, slot, spacing, 0, 0, emptyList(), problem)
        val axisX = axis(frame.widthMm, slot.widthMm, gapX, anchor.horizontal)
        val axisY = axis(frame.heightMm, slot.heightMm, gapY, anchor.vertical)
        val columns = axisX.count
        val rows = axisY.count
        if (columns == 0 || rows == 0) {
            return Layout(frame, slot, spacing, columns, rows, emptyList(), "Cards don't fit on ${frame.name} with this spacing")
        }

        val placements =
            (0 until cardCount).map { index ->
                val cell = index % (columns * rows)
                val centerX = gridPx(axisX.centerMm(cell % columns))
                val centerY = gridPx(axisY.centerMm(cell / columns))
                Placement(
                    cardIndex = index,
                    page = index / (columns * rows),
                    xPx = edge(centerX, slot.widthPx),
                    yPx = edge(centerY, slot.heightPx),
                    centerXPx = centerX,
                    centerYPx = centerY,
                )
            }
        return Layout(frame, slot, spacing, columns, rows, placements)
    }

    /** Why cards [direction] can't be laid out [periodMm] apart, or null when they can (overlapping is fine). */
    private fun tooClose(spacing: Spacing, periodMm: Double, direction: String, side: String, cardMm: Double): String? {
        if (periodMm >= Spacing.MIN_PERIOD_MM - EPSILON_MM) return null
        return when (spacing.mode) {
            SpacingMode.PERIOD -> "The pitch $direction must be at least ${Spacing.MIN_PERIOD_MM.mm()} mm"
            SpacingMode.BETWEEN -> "Cards $direction can overlap, but by less than a card's $side (${cardMm.mm()} mm)"
        }
    }

    /** [count] grid points, [pitchMm] apart from the first at [firstMm]. */
    private class Axis(val count: Int, val firstMm: Double, val pitchMm: Double) {
        fun centerMm(i: Int) = firstMm + i * pitchMm
    }

    // Small tolerance so a sheet that fits exactly is not lost to floating point error.
    private const val EPSILON_MM = 1e-6

    // Grid points are kept to a 1024th of a pixel, so the same spacing reached by different sums lands on the same one.
    private const val GRID_STEPS_PER_PX = 1024.0

    private fun gridPx(mm: Double): Double = Math.round(Units.mmToPx(mm) * GRID_STEPS_PER_PX) / GRID_STEPS_PER_PX

    /**
     * The grid points along [pageMm] for as many cards [cardMm] long as fit with [gapMm] between them (negative when
     * they overlap). The grid is centred on the page, or with [anchor] at an edge, moved to it until its first cell,
     * a pitch long, meets it (or the card itself, where cards overlap and a cell is shorter than a card). So the same
     * page, pitch and anchor give the same grid points whatever size the cards are, as long as as many fit; only
     * overlapping cards are pushed flush to the edge by their own size.
     */
    private fun axis(pageMm: Double, cardMm: Double, gapMm: Double, anchor: AxisAnchor): Axis {
        val pitch = cardMm + gapMm
        val count = floor((pageMm + gapMm + EPSILON_MM) / pitch).toInt().coerceAtLeast(0)
        val centred = (pageMm - (count - 1).coerceAtLeast(0) * pitch) / 2
        val shift = ((pageMm - (count - 1).coerceAtLeast(0) * pitch - maxOf(pitch, cardMm)) / 2).coerceAtLeast(0.0)
        val first =
            when (anchor) {
                AxisAnchor.START -> centred - shift
                AxisAnchor.CENTER -> centred
                AxisAnchor.END -> centred + shift
            }
        return Axis(count, first, pitch)
    }

    // Up to two decimals, without trailing zeros: 64.21, 3, 0.1.
    private fun Double.mm(): String = BigDecimal(this).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
}
