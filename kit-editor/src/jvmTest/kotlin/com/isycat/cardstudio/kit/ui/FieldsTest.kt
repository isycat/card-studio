package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FieldsTest {
    @Test
    fun `colours are normalised to upper case with a hash`() {
        assertEquals("#AABBCC", normaliseColor("abc"))
        assertEquals("#12AB34", normaliseColor(" #12ab34 "))
        assertEquals("#12AB3480", normaliseColor("12ab3480"))
        assertNull(normaliseColor("#12ab3"))
        assertNull(normaliseColor("#ggg"))
        assertNull(normaliseColor(""))
    }

    @Test
    fun `colours are parsed with their alpha last`() {
        assertEquals(Color(0xFF336699), parseColor("#369"))
        assertEquals(Color(0x80336699), parseColor("#33669980"))
        assertNull(parseColor("blue"))
    }

    @Test
    fun `numbers are shown rounded, without trailing zeros`() {
        assertEquals("1.5", 1.5.shown(2))
        assertEquals("2", 1.996.shown(2))
        assertEquals("0", (-0.001).shown(2))
        assertEquals("1.25", 1.245.shown(2))
    }
}
