package com.isycat.cardstudio.kit.editor

import com.isycat.cardstudio.core.CardCodec
import com.isycat.cardstudio.kit.testing.useComposeGraphics
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The `.cscard` files the kit writes, read with cardSTUDIO's own codec. */
class SheetCardFileTest {
    @BeforeTest
    fun graphics() = useComposeGraphics()

    @Test
    fun `a card file opens as cardSTUDIO's own do, its pixels as they were`() {
        val file = CardCodec.decode(runBlocking { SheetCardFile.encode(printed(TestCard("Mew ex")), "/cards/Mew ex.card") })
        val layer = file.layers.single()
        assertEquals("Color" to "/cards/Mew ex.card", layer.tag to layer.file)
        assertTrue(layer.tagSetByUser)
        assertEquals(1 to 1, layer.widthPx to layer.heightPx)
        assertEquals(0x40FF0000, CardCodec.image(layer.png).getRGB(0, 0))
        val unsaved = CardCodec.decode(runBlocking { SheetCardFile.encode(printed(TestCard("Mew ex")), null) }).layers.single()
        assertEquals("Mew ex" to null, unsaved.name to unsaved.file)
    }
}
