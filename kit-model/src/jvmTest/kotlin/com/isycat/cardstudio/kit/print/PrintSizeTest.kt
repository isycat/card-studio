package com.isycat.cardstudio.kit.print

import kotlin.test.Test
import kotlin.test.assertEquals

class PrintSizeTest {
    /** "pokemon and magic cards might be 88.9x63.5/64/64.2 ... instead of 88x63, fix it". */
    @Test
    fun `a standard card prints 63 by 88 mm on the sheet`() {
        assertEquals(63.0, PrintSize.mm(PrintSize.CARD_WIDTH_PX), HALF_PIXEL_MM)
        assertEquals(88.0, PrintSize.mm(PrintSize.CARD_HEIGHT_PX), HALF_PIXEL_MM)
        assertEquals(89.9, PrintSize.mm(4000), 1e-9, "the sheet's scale")
    }

    private companion object {
        val HALF_PIXEL_MM = 0.5 / PrintSize.PX_PER_MM
    }
}
