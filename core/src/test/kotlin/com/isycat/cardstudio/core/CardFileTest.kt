package com.isycat.cardstudio.core

import java.awt.image.BufferedImage
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CardFileTest {
    /** Noise, so the PNG doesn't compress away: this one is a few megabytes of base64. */
    private fun noise(width: Int, height: Int): BufferedImage {
        val random = Random(1)
        return BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).apply {
            for (y in 0 until height) for (x in 0 until width) setRGB(x, y, random.nextInt())
        }
    }

    @Test
    fun `a card file reads back with its layers and full-size images`() {
        val image = noise(1000, 1400)
        val card =
            CardFile(
                CardFile.CURRENT_VERSION,
                widthPx = 900,
                heightPx = 1260,
                layers =
                listOf(
                    CardLayerEntry("Color", file = "D:/cards/absol.png", widthPx = 1000, heightPx = 1400, png = CardCodec.png(image)),
                    CardLayerEntry(
                        "Foil",
                        tagSetByUser = true,
                        url = "https://example.com/foil.png",
                        widthPx = 1,
                        heightPx = 1,
                        png = CardCodec.png(noise(1, 1)),
                    ),
                ),
            )

        val text = CardCodec.encode(card)
        assertTrue(text.length > 3 * 1024 * 1024, "big enough to pass YAML's default size limit")
        assertTrue(text.lines().all { it.length <= 120 }, "the image is wrapped in short lines")
        val read = CardCodec.decode(text)

        assertEquals(card, read)
        val decoded = CardCodec.image(read.layers.first().png)
        assertEquals(image.getRGB(0, 0, 1000, 1400, null, 0, 1000).toList(), decoded.getRGB(0, 0, 1000, 1400, null, 0, 1000).toList())
    }

    @Test
    fun `a card from a newer app says so`() {
        val error = assertFailsWith<IllegalArgumentException> { CardCodec.decode("version: 99\nlayers: []\n") }
        assertTrue("newer cardSTUDIO" in error.message.orEmpty())
        assertFailsWith<IllegalArgumentException> { CardCodec.decode("tag: Color\n") }
    }
}
