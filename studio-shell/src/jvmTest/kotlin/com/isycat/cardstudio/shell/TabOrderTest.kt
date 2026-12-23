package com.isycat.cardstudio.shell

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * a new tab "inserted before my PTCG one instead of at the end", and "I can't drag to re-order
 * tabs". Tabs keep the order they were opened in, new ones at the end; a moved tab stays moved; one tab can take the
 * place of another, as a tool picked on the new tab takes the new tab's.
 */
class TabOrderTest {
    private val order = TabOrder<String>()

    private fun arrange(vararg tabs: String) = order.arrange(tabs.toList()) { it }

    @Test
    fun `new tabs go at the end, whatever order they're listed in`() {
        assertEquals(listOf("ptcg"), arrange("ptcg"))
        assertEquals(listOf("ptcg", "mtg"), arrange("mtg", "ptcg"))
        assertEquals(listOf("ptcg", "mtg", "sheet"), arrange("sheet", "mtg", "ptcg"))
    }

    @Test
    fun `a moved tab stays where it was moved, and later tabs go after it`() {
        val tabs = arrange("a", "b", "c")
        assert(order.move(tabs, { it }, 2, 0))
        assertEquals(listOf("c", "a", "b"), arrange("a", "b", "c"))
        assertEquals(listOf("c", "a", "b", "d"), arrange("d", "a", "b", "c"))
        assertFalse(order.move(tabs, { it }, 0, 5), "a move outside the tabs does nothing")
    }

    @Test
    fun `a closed tab is forgotten, and a tab can take another's place`() {
        arrange("a", "new", "b")
        val place = order.placeOf("new")
        assertEquals(listOf("a", "b"), arrange("a", "b"))
        assertNull(order.placeOf("new"))
        arrange("a", "b", "started")
        order.place("started", checkNotNull(place))
        assertEquals(listOf("a", "started", "b"), arrange("a", "b", "started"))
    }

    @Test
    fun `after a close, the tab now there is shown, or the last, or none`() {
        assertEquals(1, tabBeside(1, 3))
        assertEquals(1, tabBeside(2, 2))
        assertNull(tabBeside(0, 0))
    }
}
