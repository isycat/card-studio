package com.isycat.cardstudio.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SheetGeometryTest {
    private val card = CardSize(1000, 1400)
    private val cards = List(4) { SheetCard(card) }

    private fun layout(anchor: Anchor = Anchor.DEFAULT) = LayoutEngine.layout(cards.size, card, PageFrame.A4, Spacing.gap(3.0), anchor)

    @Test
    fun `without fill nothing bleeds`() {
        val areas = layout().areas(cards, page = 0)
        assertEquals(4, areas.size)
        assertTrue(areas.all { it.bleed == Bleed.NONE })
    }

    @Test
    fun `neighbours split the gap between them and the outer edges get the margin`() {
        val areas = layout().areas(cards, page = 0, Fill(1.0)).sortedBy { it.cardIndex }
        val margin = Units.mmToPxRounded(1.0)
        val gap = areas[1].left - areas[0].right

        assertEquals(gap / 2, areas[0].bleed.right, "the left card takes the smaller half")
        assertEquals(gap, areas[0].bleed.right + areas[1].bleed.left, "together they close the gap")
        assertEquals(Bleed(margin, margin, gap / 2, margin), areas[0].bleed)
        assertEquals(margin, areas[3].bleed.right)
    }

    @Test
    fun `a margin never reaches past the page`() {
        val areas = layout(Anchor(AxisAnchor.START, AxisAnchor.START)).areas(cards, page = 0, Fill(50.0))
        val first = areas.first { it.cardIndex == 0 }
        assertEquals(first.left, first.bleed.left)
        assertEquals(first.top, first.bleed.top)
    }

    @Test
    fun `a forced size scales every image of the card by the same amount`() {
        val resized = SheetCard(CardSize(500, 700), natural = card)
        assertEquals(CardSize(500, 700), resized.scaled(card))
        assertEquals(CardSize(400, 700), resized.scaled(CardSize(800, 1400)))
        assertEquals(CardSize(800, 1400), SheetCard(card).scaled(CardSize(800, 1400)))
    }
}
