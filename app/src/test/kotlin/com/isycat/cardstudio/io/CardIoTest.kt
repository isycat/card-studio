package com.isycat.cardstudio.io

import com.isycat.cardstudio.Card
import com.isycat.cardstudio.CardLayer
import com.isycat.cardstudio.core.CardSize
import com.isycat.cardstudio.core.ImageLoader
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.LayerSettings
import com.isycat.cardstudio.core.LayerTag
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class CardIoTest {
    private val dir = Files.createTempDirectory("cards").toFile()

    private fun image(rgb: Int) = BufferedImage(20, 28, BufferedImage.TYPE_INT_ARGB).apply { setRGB(3, 4, rgb) }

    private fun pixels(image: BufferedImage) = image.getRGB(0, 0, image.width, image.height, null, 0, image.width).toList()

    /** "[.cscard] yaml… includes layers (tagged layers) with actual image data, source paths/URLs". */
    @Test
    fun `a card file brings back the tagged layers, their images and where they came from`() {
        val art = File(dir, "Mega Absol.png").also { ImageIO.write(image(0xFF112233.toInt()), "png", it) }
        val card =
            Card(
                7,
                listOf(
                    CardLayer(ImageLoader.load(art), LayerTag.COLOR),
                    CardLayer(
                        LayerImage(ImageSource.FromWeb("https://example.com/foil.png"), image(0x80FFD700.toInt())),
                        LayerTag("Gold foil"),
                        tagSetByUser = true,
                    ),
                    CardLayer(
                        LayerImage(ImageSource.Pasted("Pasted image"), image(0xFFFFFFFF.toInt())),
                        LayerTag.WHITE,
                        settings = LayerSettings(opacity = 0.75, ditherDotMm = 0.15),
                    ),
                ),
                forcedSize = CardSize(18, 25),
            )
        val file = File(dir, "${CardIo.nameFor(card)}.cscard")

        CardIo.write(card, file)
        art.delete()
        val read = CardIo.read(file)

        assertEquals("Mega Absol.cscard", file.name)
        assertEquals(listOf("Color", "Gold foil", "White"), read.layers.map { it.tag.name })
        assertEquals(listOf(false, true, false), read.layers.map { it.tagSetByUser })
        assertEquals(card.layers.map { it.image.source }, read.layers.map { it.image.source })
        assertEquals(card.layers.map { pixels(it.image.image) }, read.layers.map { pixels(it.image.image) })
        assertEquals(card.layers.map { it.settings }, read.layers.map { it.settings })
        assertEquals(CardSize(18, 25), read.forcedSize)
        // Its images are the card's own, not its sources' (gone here), so a project will save copies of them.
        read.layers.forEach { assertNull(it.image.stored) }
    }

    @Test
    fun `a card with a missing image isn't exported`() {
        val card = Card(1, listOf(CardLayer(ImageLoader.missing(File(dir, "gone.png"), CardSize(20, 28)), LayerTag.COLOR)))
        assertFailsWith<IllegalArgumentException> { CardIo.write(card, File(dir, "gone.cscard")) }
    }
}
