package com.isycat.cardstudio.io

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import com.isycat.cardstudio.generator.GeneratorCard
import com.isycat.cardstudio.generator.GeneratorLayer
import com.isycat.cardstudio.kit.desktop.toPluginCard
import com.isycat.cardstudio.kit.editor.SheetCardFile
import com.isycat.cardstudio.ui.toCard
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class WebCardFileTest {
    private val dir = Files.createTempDirectory("web-cards").toFile()

    /** A card-sized picture: a solid block, a see-through one and a half-transparent one, on nothing. */
    private fun picture(color: Color): ImageBitmap = ImageBitmap(30, 42).also { image ->
        val canvas = Canvas(image)
        canvas.drawRect(Rect(2f, 3f, 20f, 30f), Paint().apply { this.color = color })
        canvas.drawRect(Rect(10f, 20f, 28f, 40f), Paint().apply { this.color = color.copy(alpha = 0.5f) })
        canvas.drawRect(Rect(0f, 0f, 30f, 2f), Paint().apply { this.color = Color(0x3366CC99) })
    }

    private fun pixels(image: BufferedImage) = image.getRGB(0, 0, image.width, image.height, null, 0, image.width).toList()

    /**
     * the web app's sheet-compatible .cscard export must load in the desktop app's sheet exactly like
     * one exported on the desktop.
     */
    @Test
    fun `a card file the web app writes opens in the sheet as the desktop's own does`() {
        val card =
            GeneratorCard(
                "Mew ex",
                listOf(
                    GeneratorLayer("White", picture(Color.White)),
                    GeneratorLayer("Color", picture(Color(0xFFE040A0)), File(dir, "Mew ex.ptcgcard").path),
                    GeneratorLayer(" Gold foil ", picture(Color(0xFFFFD700)), "https://example.com/foil.png"),
                ),
            )
        val web = File(dir, "web.cscard").apply { writeText(SheetCardFile.encode(card)) }
        val desktop = File(dir, "desktop.cscard").also { CardIo.write(card.toPluginCard().toCard(), it) }

        val fromWeb = CardIo.read(web)
        val fromDesktop = CardIo.read(desktop)
        assertEquals(listOf("White", "Color", "Gold foil"), fromWeb.layers.map { it.tag.name })
        assertEquals(fromDesktop.layers.map { it.tag.name }, fromWeb.layers.map { it.tag.name })
        assertEquals(fromDesktop.layers.map { it.tagSetByUser }, fromWeb.layers.map { it.tagSetByUser })
        assertEquals(fromDesktop.layers.map { it.image.source }, fromWeb.layers.map { it.image.source })
        assertEquals(fromDesktop.layers.map { it.settings }, fromWeb.layers.map { it.settings })
        assertEquals(fromDesktop.layers.map { it.size }, fromWeb.layers.map { it.size })
        assertEquals(fromDesktop.layers.map { pixels(it.image.image) }, fromWeb.layers.map { pixels(it.image.image) })
        assertEquals(fromDesktop.forcedSize, fromWeb.forcedSize)
    }
}
