package com.isycat.cardstudio.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LayoutEngineTest {
    // A standard 63.5 x 88.9mm-ish card at the reference scale.
    private val card = CardSize(2825, 4000)
    private val topLeft = Anchor(AxisAnchor.START, AxisAnchor.START)

    @Test
    fun `between spacing is the gap between neighbouring cards`() {
        val layout = LayoutEngine.layout(9, card, PageFrame.A4, Spacing.gap(3.0), topLeft)
        assertEquals(3, layout.columns)
        assertEquals(3, layout.rows)
        val (first, second) = layout.placements
        // The grid's first cell meets the corner, so the first card sits half a gap in from it.
        assertEquals(Units.mmToPxRounded(1.5), first.xPx)
        assertEquals(Units.mmToPxRounded(1.5), first.yPx)
        assertEquals(Units.mmToPx(card.widthMm + 3.0), second.centerXPx - first.centerXPx, GRID_TOLERANCE_PX)
        assertEquals(Units.mmToPx(card.heightMm + 3.0), layout.placements[3].centerYPx - first.centerYPx, GRID_TOLERANCE_PX)
    }

    /** period spacing only moved the grid, because it was read as a gap like "in between". */
    @Test
    fun `period spacing is the distance from one card to the next`() {
        val layout = LayoutEngine.layout(9, card, PageFrame.A4, Spacing(70.0, 95.0, SpacingMode.PERIOD), topLeft)
        val (first, second) = layout.placements
        assertEquals(Units.mmToPx(70.0), second.centerXPx - first.centerXPx, GRID_TOLERANCE_PX)
        assertEquals(Units.mmToPx(95.0), layout.placements[layout.columns].centerYPx - first.centerYPx, GRID_TOLERANCE_PX)
    }

    @Test
    fun `the same numbers lay out differently as a period and as a gap`() {
        val period = LayoutEngine.layout(2, card, PageFrame.A4, Spacing(70.0, 95.0, SpacingMode.PERIOD))
        val gap = LayoutEngine.layout(2, card, PageFrame.A4, Spacing(70.0, 95.0, SpacingMode.BETWEEN))
        assertTrue(period.placements[1].xPx - period.placements[0].xPx < gap.placements[1].xPx - gap.placements[0].xPx)
    }

    /** "I put a period of 1mm and they don't even overlap". */
    @Test
    fun `a period smaller than the card overlaps the cards`() {
        val layout = LayoutEngine.layout(200, card, PageFrame.A4, Spacing(1.0, 25.0, SpacingMode.PERIOD), topLeft)
        assertTrue(layout.fits)
        val (first, second) = layout.placements
        assertEquals(Units.mmToPx(1.0), second.centerXPx - first.centerXPx, GRID_TOLERANCE_PX)
        // Every 1 mm step that still leaves the last card on the page: (210 - 63.49) / 1 + 1.
        assertEquals(147, layout.columns)
        assertEquals(Units.mmToPx(25.0), layout.placements[layout.columns].centerYPx - first.centerYPx, GRID_TOLERANCE_PX)
        // Overlapping cards are pushed right up to the corner.
        assertEquals(0, first.xPx)
        assertEquals(0, first.yPx)
    }

    @Test
    fun `a negative gap overlaps the cards like the matching period`() {
        val gap = LayoutEngine.layout(4, card, PageFrame.A4, Spacing(-20.0, -30.0, SpacingMode.BETWEEN))
        val period = LayoutEngine.layout(4, card, PageFrame.A4, Spacing(card.widthMm - 20.0, card.heightMm - 30.0, SpacingMode.PERIOD))
        assertTrue(gap.fits)
        assertEquals(period.placements, gap.placements)
    }

    @Test
    fun `cards closer than the minimum period are refused with a reason`() {
        val period = LayoutEngine.layout(2, card, PageFrame.A4, Spacing(0.0, 25.0, SpacingMode.PERIOD))
        assertFalse(period.fits)
        assertEquals("The pitch across must be at least 0.1 mm", period.problem)
        val gap = LayoutEngine.layout(2, card, PageFrame.A4, Spacing(3.0, -card.heightMm, SpacingMode.BETWEEN))
        assertFalse(gap.fits)
        assertEquals("Cards down can overlap, but by less than a card's height (89.9 mm)", gap.problem)
    }

    @Test
    fun `converting between modes keeps the layout`() {
        val gap = Spacing(4.0, 6.0, SpacingMode.BETWEEN)
        val period = gap.convertedTo(SpacingMode.PERIOD, card)
        assertEquals(card.widthMm + 4.0, period.xMm, 1e-9)
        assertEquals(card.heightMm + 6.0, period.yMm, 1e-9)
        assertEquals(
            LayoutEngine.layout(4, card, PageFrame.A4, gap),
            LayoutEngine.layout(4, card, PageFrame.A4, period).copy(spacing = gap),
        )
        assertEquals(gap.xMm, period.convertedTo(SpacingMode.BETWEEN, card).xMm, 1e-9)
    }

    @Test
    fun `the anchor places the block of cards on the page`() {
        val gap = Spacing.gap(3.0)
        val centred = LayoutEngine.layout(9, card, PageFrame.A4, gap)
        val left = centred.placements[0].xPx
        val right = PageFrame.A4.widthPx - (centred.placements[2].xPx + card.widthPx)
        assertTrue(kotlin.math.abs(left - right) <= 1, "left $left right $right")

        // At an edge, the grid's last cell meets it, so the last card sits half a gap in from it.
        val bottomRight = LayoutEngine.layout(9, card, PageFrame.A4, gap, Anchor(AxisAnchor.END, AxisAnchor.END))
        val last = bottomRight.placements.last()
        val halfGap = Units.mmToPxRounded(1.5)
        assertTrue(kotlin.math.abs(PageFrame.A4.widthPx - (last.xPx + card.widthPx) - halfGap) <= 1)
        assertTrue(kotlin.math.abs(PageFrame.A4.heightPx - (last.yPx + card.heightPx) - halfGap) <= 1)
    }

    /**
     * "If we have the same layout across/down we should produce the exact same grid, cards centered
     * on the center points. We are doing duplex printing so we need to be able to align the sheet perfectly when
     * flipping on the printer."
     */
    @Test
    fun `the same pitch gives the same grid points whatever size the cards are`() {
        val pitch = Spacing(67.21, 92.9, SpacingMode.PERIOD)
        val sizes = listOf(CardSize(2857, 4000), CardSize(2825, 3950), CardSize(2900, 4050), CardSize(2600, 3700))
        AxisAnchor.entries.forEach { horizontal ->
            AxisAnchor.entries.forEach { vertical ->
                val anchor = Anchor(horizontal, vertical)
                val grids = sizes.map { size -> LayoutEngine.layout(9, size, PageFrame.A4, pitch, anchor) }
                grids.forEach { grid ->
                    assertEquals(3 to 3, grid.columns to grid.rows, "$anchor")
                    assertEquals(centres(grids[0]), centres(grid), "$anchor")
                }
            }
        }
    }

    @Test
    fun `every card is centred on its grid point to within half a pixel, whatever its size`() {
        val layout = LayoutEngine.layout(9, CardSize(2900, 4051), PageFrame.A4)
        layout.placements.forEach { placement ->
            listOf(2900, 2899, 2857, 1001, 1000).forEach { width ->
                val centre = layout.imageX(placement, width) + width / 2.0
                assertTrue(kotlin.math.abs(centre - placement.centerXPx) <= 0.5, "$width px wide: $centre for ${placement.centerXPx}")
            }
            listOf(4051, 4000, 3999).forEach { height ->
                val centre = layout.imageY(placement, height) + height / 2.0
                assertTrue(kotlin.math.abs(centre - placement.centerYPx) <= 0.5, "$height px tall: $centre for ${placement.centerYPx}")
            }
        }
    }

    @Test
    fun `an exact fit is kept`() {
        val frame = PageFrame.custom(card.widthMm * 2 + 5, card.heightMm)
        val layout = LayoutEngine.layout(2, card, frame, Spacing.gap(5.0))
        assertEquals(2, layout.columns)
        assertEquals(1, layout.rows)
    }

    @Test
    fun `overflowing cards go onto further pages`() {
        val layout = LayoutEngine.layout(10, card, PageFrame.A4)
        assertEquals(2, layout.pageCount)
        assertEquals(1, layout.placements.last().page)
        assertEquals(layout.placements.first().xPx, layout.placements.last().xPx)
    }

    @Test
    fun `a card bigger than the page does not fit`() {
        val layout = LayoutEngine.layout(1, CardSize(20000, 4000), PageFrame.A4)
        assertFalse(layout.fits)
        assertTrue(layout.placements.isEmpty())
    }

    @Test
    fun `cards of different sizes share a slot as big as the largest`() {
        val slot = CardSize.slot(listOf(CardSize(2825, 4000), CardSize(2900, 3900), CardSize(1000, 1000)))
        assertEquals(CardSize(2900, 4000), slot)
        assertEquals(null, CardSize.slot(emptyList()))

        val layout = LayoutEngine.layout(2, assertNotNull(slot), PageFrame.A4, Spacing.gap(3.0))
        val placement = layout.placements[1]
        assertEquals(placement.xPx + 950, layout.imageX(placement, 1000))
        assertEquals(placement.yPx + 1500, layout.imageY(placement, 1000))
    }

    @Test
    fun `defaults are period spacing leaving 3 mm between standard cards, centred on a4`() {
        assertEquals(SpacingMode.PERIOD, Spacing.DEFAULT.mode)
        assertEquals(Spacing(66.0, 91.0, SpacingMode.PERIOD), Spacing.DEFAULT, "a 63 x 88 mm card's pitch, in round millimetres")
        // To within half a pixel, as the card is drawn to whole pixels.
        assertEquals(Spacing.DEFAULT_GAP_MM, Spacing.DEFAULT.gapXMm(CardSize.REFERENCE), 0.5 / Units.PX_PER_MM)
        assertEquals(Spacing.DEFAULT_GAP_MM, Spacing.DEFAULT.gapYMm(CardSize.REFERENCE), 0.5 / Units.PX_PER_MM)
        assertEquals(Anchor(AxisAnchor.CENTER, AxisAnchor.CENTER), Anchor.DEFAULT)
        assertEquals(PageFrame.A4, PageFrame.DEFAULT)
    }

    private fun centres(layout: Layout) = layout.placements.map { it.centerXPx to it.centerYPx }

    private companion object {
        // Grid points are kept to a 1024th of a pixel.
        const val GRID_TOLERANCE_PX = 1e-3
    }
}
