package com.isycat.cardstudio.kit.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class PrintLayersTest {
    private val layers = listOf("White", "Color")

    /** the card plugins' Print layers group is the kit's. */
    @Test
    fun `a toggle switches one layer and keeps the layers' order`() {
        assertEquals(listOf("White", "Color"), toggled(listOf("Color"), "White", layers))
        assertEquals(listOf("Color"), toggled(listOf("White", "Color"), "White", layers))
        assertEquals(emptyList(), toggled(listOf("Color"), "Color", layers))
    }
}
