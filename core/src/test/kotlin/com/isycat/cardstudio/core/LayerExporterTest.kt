package com.isycat.cardstudio.core

import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LayerExporterTest {
    private val card = CardSize(200, 300)
    private val frame = PageFrame.custom(Units.pxToMm(1000), Units.pxToMm(1000))

    private fun solid(color: Color) = BufferedImage(card.widthPx, card.heightPx, BufferedImage.TYPE_INT_ARGB).apply {
        createGraphics().run {
            this.color = color
            fillRect(0, 0, width, height)
            dispose()
        }
    }

    @Test
    fun `exports one full res png per layer across all cards`() {
        val dir = Files.createTempDirectory("export").toFile()
        val layers =
            listOf(
                SheetLayer.of("color", listOf(solid(Color.RED), solid(Color.GREEN), solid(Color.RED))),
                // Card 2 has no depth layer.
                SheetLayer.of("depth", listOf(solid(Color.BLUE), null, solid(Color.BLUE))),
            )
        val layout = LayoutEngine.layout(3, card, frame, Spacing.gap(2.0))

        val files = LayerExporter.export(layout, layers, dir)

        assertEquals(listOf("color.png", "depth.png"), files.map { it.name })
        val layer1 = ImageIO.read(files[0])
        val layer2 = ImageIO.read(files[1])
        assertEquals(frame.widthPx, layer1.width)
        assertEquals(frame.heightPx, layer1.height)
        val p = layout.placements
        assertEquals(Color.GREEN.rgb, layer1.getRGB(p[1].xPx + 5, p[1].yPx + 5))
        assertEquals(Color.BLUE.rgb, layer2.getRGB(p[2].xPx + 5, p[2].yPx + 5))
        // Card 2 has no depth layer, so its slot stays transparent.
        assertEquals(0, layer2.getRGB(p[1].xPx + 5, p[1].yPx + 5) ushr 24)
    }

    @Test
    fun `png carries the print resolution`() {
        val file = Files.createTempFile("dpi", ".png").toFile()
        LayerExporter.writePng(solid(Color.RED), file)
        assertEquals(Units.PX_PER_MM, LayerExporter.readPxPerMm(file)!!, 0.001)
    }

    /** cards of different sizes on one sheet are a valid situation, not an error. */
    @Test
    fun `a smaller image is centred in its card's slot`() {
        val small = BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB).apply { setRGB(0, 0, Color.RED.rgb) }
        val layout = LayoutEngine.layout(2, card, frame, Spacing.gap(2.0))
        val sheet = LayerExporter.render(layout, Print.each(listOf(solid(Color.GREEN), small)), 0)
        val slot = layout.placements[1]
        assertEquals(Color.RED.rgb, sheet.getRGB(slot.xPx + 50, slot.yPx + 100))
        assertEquals(0, sheet.getRGB(slot.xPx + 49, slot.yPx + 99) ushr 24)
    }

    /** "We need to be able to force the size of a card in mm or px". */
    @Test
    fun `a card with a forced size prints its image scaled to it`() {
        val half = CardSize(100, 150)
        val layout = LayoutEngine.layout(1, half, frame, anchor = Anchor(AxisAnchor.START, AxisAnchor.START))
        val sheet = LayerExporter.render(layout, Print.each(listOf(solid(Color.GREEN))), 0, cards = listOf(SheetCard(half, card)))
        val slot = layout.placements.single()
        assertEquals(Color.GREEN.rgb, sheet.getRGB(slot.xPx, slot.yPx))
        assertEquals(Color.GREEN.rgb, sheet.getRGB(slot.xPx + 99, slot.yPx + 149))
        assertEquals(0, sheet.getRGB(slot.xPx + 100, slot.yPx + 150) ushr 24)
    }

    /** fill "seamlessly fills the gaps between cards (helps with card cutting) and outer edges". */
    @Test
    fun `fill stretches each card's edges halfway into the gaps and a margin past the outside`() {
        val gapPx = Units.mmToPxRounded(2.0)
        val layout = LayoutEngine.layout(2, card, frame, Spacing.gap(2.0), Anchor(AxisAnchor.CENTER, AxisAnchor.CENTER))
        val sheet = LayerExporter.render(layout, Print.each(listOf(solid(Color.RED), solid(Color.BLUE))), 0, fill = Fill(1.0))
        val (first, second) = layout.placements
        val firstRight = first.xPx + card.widthPx
        // The gap is split between the two cards' colours, with nothing left showing between them.
        assertEquals(Color.RED.rgb, sheet.getRGB(firstRight + gapPx / 2 - 1, first.yPx + 10))
        assertEquals(Color.BLUE.rgb, sheet.getRGB(firstRight + gapPx / 2, first.yPx + 10))
        assertEquals(second.xPx, firstRight + gapPx)
        // Outer edges get the margin, and no more.
        val margin = Units.mmToPxRounded(1.0)
        assertEquals(Color.RED.rgb, sheet.getRGB(first.xPx - margin, first.yPx - margin))
        assertEquals(0, sheet.getRGB(first.xPx - margin - 1, first.yPx + 10) ushr 24)
        assertEquals(0, sheet.getRGB(first.xPx + 10, first.yPx - margin - 1) ushr 24)
    }

    @Test
    fun `without fill nothing is drawn outside the cards`() {
        val layout = LayoutEngine.layout(2, card, frame, Spacing.gap(2.0))
        val sheet = LayerExporter.render(layout, Print.each(listOf(solid(Color.RED), solid(Color.BLUE))), 0)
        val first = layout.placements[0]
        assertEquals(0, sheet.getRGB(first.xPx + card.widthPx, first.yPx + 10) ushr 24)
    }

    @Test
    fun `an image bigger than the slot is rejected`() {
        val layout = LayoutEngine.layout(1, card, frame)
        val wrong = listOf(BufferedImage(card.widthPx + 1, card.heightPx, BufferedImage.TYPE_INT_ARGB))
        assertFailsWith<IllegalArgumentException> { LayerExporter.render(layout, Print.each(wrong), 0) }
    }

    @Test
    fun `pages beyond the first get their own files`() {
        val dir = Files.createTempDirectory("pages").toFile()
        // 3 columns x 2 rows fit per page, so 7 cards need two pages.
        val layout = LayoutEngine.layout(7, card, frame, Spacing.gap(2.0))
        val files = LayerExporter.export(layout, listOf(SheetLayer.of("color", List(7) { solid(Color.RED) })), dir)
        assertEquals(listOf("color-page-1.png", "color-page-2.png"), files.map { it.name })
    }

    @Test
    fun `layers with the same file name don't overwrite each other`() {
        val dir = Files.createTempDirectory("names").toFile()
        val layout = LayoutEngine.layout(1, card, frame, Spacing.gap(2.0))
        val images = listOf(solid(Color.RED))
        val files = LayerExporter.export(layout, listOf(SheetLayer.of("foil", images), SheetLayer.of("foil", images)), dir)
        assertEquals(listOf("foil.png", "foil-2.png"), files.map { it.name })
    }

    /** several layers can share a tag, merged in order. */
    @Test
    fun `a card's prints for a layer are merged bottom first`() {
        val layout = LayoutEngine.layout(1, card, frame)
        val top = BufferedImage(card.widthPx, card.heightPx, BufferedImage.TYPE_INT_ARGB).apply { setRGB(0, 0, Color.BLUE.rgb) }
        val sheet = LayerExporter.render(layout, listOf(listOf(Print(solid(Color.RED)), Print(top))), 0)
        val p = layout.placements[0]
        assertEquals(Color.BLUE.rgb, sheet.getRGB(p.xPx, p.yPx))
        assertEquals(Color.RED.rgb, sheet.getRGB(p.xPx + 5, p.yPx + 5))
    }

    @Test
    fun `a processed print is drawn with its processing`() {
        val layout = LayoutEngine.layout(1, card, frame)
        val sheet = LayerExporter.render(layout, listOf(listOf(Print(solid(Color.RED), Processing(opacity = 0.5)))), 0)
        val p = layout.placements[0]
        assertEquals(128, sheet.getRGB(p.xPx + 5, p.yPx + 5) ushr 24)
    }

    @Test
    fun `with fill a dithered print's dots run on into the bleed`() {
        val layout = LayoutEngine.layout(2, card, frame, Spacing.gap(2.0))
        val half = Color(255, 255, 255, 128)
        val prints = List(2) { listOf(Print(solid(half), Processing(ditherDotMm = 0.1))) }
        val sheet = LayerExporter.render(layout, prints, 0, fill = Fill(1.0))
        val p = layout.placements[0]
        val gap = (p.xPx + card.widthPx until p.xPx + card.widthPx + Units.mmToPxRounded(1.0)).map { sheet.getRGB(it, p.yPx + 50) ushr 24 }
        // Every pixel is a dot or not, and the bleed holds both, not one colour stretched along.
        assertTrue(gap.all { it == 0 || it == 255 }, "$gap")
        assertEquals(setOf(0, 255), gap.toSet(), "$gap")
    }
}
