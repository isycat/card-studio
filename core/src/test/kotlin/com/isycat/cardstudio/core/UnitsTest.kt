package com.isycat.cardstudio.core

import kotlin.test.Test
import kotlin.test.assertEquals

class UnitsTest {
    @Test
    fun `4000px is 89_9mm`() {
        assertEquals(89.9, Units.pxToMm(4000), 1e-9)
        assertEquals(4000.0, Units.mmToPx(89.9), 1e-9)
    }

    @Test
    fun `a4 is about 9344 by 13215 px`() {
        assertEquals(9344, PageFrame.A4.widthPx)
        assertEquals(13215, PageFrame.A4.heightPx)
    }

    @Test
    fun `pixels read back as the simplest mm that comes to them`() {
        assertEquals(50.0, Units.simplestMm(Units.mmToPxRounded(50.0)))
        assertEquals(63.5, Units.simplestMm(Units.mmToPxRounded(63.5)))
        assertEquals(89.9, Units.simplestMm(4000))
        assertEquals(Units.mmToPxRounded(Units.simplestMm(2857)), 2857)
    }

    /** "pokemon and magic cards might be 88.9x63.5/64/64.2 ... instead of 88x63, fix it". */
    @Test
    fun `a standard card is 63 by 88 mm`() {
        assertEquals(63.0, CardSize.REFERENCE.widthMm, HALF_PIXEL_MM)
        assertEquals(88.0, CardSize.REFERENCE.heightMm, HALF_PIXEL_MM)
    }

    private companion object {
        val HALF_PIXEL_MM = Units.pxToMm(1) / 2
    }
}
