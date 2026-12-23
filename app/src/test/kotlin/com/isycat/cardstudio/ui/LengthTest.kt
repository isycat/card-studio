package com.isycat.cardstudio.ui

import com.isycat.cardstudio.core.Units
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LengthTest {
    /** "in mm or px (no unit specified defaults to mm)". */
    @Test
    fun `a length is mm unless it says px`() {
        assertEquals(Units.mmToPx(63.5), lengthPx("63.5"))
        assertEquals(Units.mmToPx(63.5), lengthPx("63.5 mm"))
        assertEquals(Units.mmToPx(67.5), lengthPx("63.5mm + 4"))
        assertEquals(2825.0, lengthPx("2825px"))
        assertEquals(2830.0, lengthPx("2825 PX + 5"))
    }

    @Test
    fun `a length can't mix units or be anything but a number or sum`() {
        assertNull(lengthPx("63.5mm + 10px"))
        assertNull(lengthPx("big"))
        assertNull(lengthPx(""))
    }
}
