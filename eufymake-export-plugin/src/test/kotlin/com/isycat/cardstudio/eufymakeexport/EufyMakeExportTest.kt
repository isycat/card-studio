package com.isycat.cardstudio.eufymakeexport

import com.isycat.cardstudio.plugin.ExportPage
import com.isycat.cardstudio.plugin.ExportSheet
import com.isycat.cardstudio.plugin.ExportTag
import com.isycat.eufymake.Corner
import com.isycat.eufymake.EmpfFile
import com.isycat.eufymake.ImageLayer
import com.isycat.eufymake.Ink
import com.isycat.eufymake.Material
import com.isycat.eufymake.PrintOrder
import com.isycat.eufymake.PrintQuality
import com.isycat.eufymake.PrintSettings
import com.isycat.eufymake.Rotation
import com.isycat.eufymake.TextureInk
import com.isycat.eufymake.TextureLayer
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class EufyMakeExportTest {
    private val color = ExportTag("Color", ExportTag.Kind.COLOR)
    private val white = ExportTag("White", ExportTag.Kind.WHITE)
    private val depth = ExportTag("Depth", ExportTag.Kind.DEPTH)
    private val foil = ExportTag("Gold foil", ExportTag.Kind.CUSTOM)

    /** An A4 page (at a fifth of a pixel per mm, to stay small) with a sheet per tag, the depth's white at [depthMm]. */
    private fun page(depthMm: Double = 0.3, vararg tags: ExportTag = arrayOf(white, color, depth)) = ExportPage(
        number = 1,
        widthMm = 210.0,
        heightMm = 297.0,
        sheets = tags.map { tag ->
            ExportSheet(tag, depthMm.takeIf { tag == depth }) { BufferedImage(42, 59, BufferedImage.TYPE_INT_ARGB) }
        },
        cards = emptyList(),
    )

    /** high quality, sequential print order, plastic; the page landscape at 0,0 from the bottom right. */
    @Test
    fun `by default each tag is a whole page, landscape in the bed's bottom-right corner`() {
        val project = EufyMakeExport.project("Deck", page(), EufyMakeSettings())

        assertEquals(PrintSettings(Material.PLASTIC, PrintQuality.HIGH, PrintOrder.SEQUENTIAL), project.print)
        assertEquals(listOf("White", "Color", "Depth"), project.layers.map { it.name }, "bottom first, in the project's layer order")
        project.layers.forEach { layer ->
            assertEquals(Rotation.ANTICLOCKWISE, layer.rotation, "not clockwise, the other way")
            assertEquals(297.0, layer.bounds.width.millimetres, MM)
            assertEquals(210.0, layer.bounds.height.millimetres, MM)
            assertEquals(333.0, layer.bounds.right.millimetres, MM)
            assertEquals(418.0, layer.bounds.bottom.millimetres, MM)
        }
        assertTrue(project.layersOutsideBed.isEmpty())
    }

    @Test
    fun `white prints in white ink, the rest in colour, and depth is raised in gloss at its height`() {
        val project = EufyMakeExport.project("Deck", page(depthMm = 0.5, white, color, foil, depth), EufyMakeSettings())

        val (whiteLayer, colorLayer, foilLayer, depthLayer) = project.layers
        assertEquals(Ink.White(), assertIs<ImageLayer>(whiteLayer).ink)
        assertEquals(Ink.Cmyk(), assertIs<ImageLayer>(colorLayer).ink)
        assertEquals(Ink.Cmyk(), assertIs<ImageLayer>(foilLayer).ink)
        val texture = assertIs<TextureLayer>(depthLayer)
        assertEquals(TextureInk.GLOSS, texture.ink)
        assertEquals(0.5, texture.thickness.millimetres, MM)
    }

    @Test
    fun `the settings choose each tag's ink, the depth's ink and where the page goes`() {
        val settings =
            EufyMakeSettings(rotation = Rotation.NONE, corner = Corner.TOP_LEFT, xMm = 10.0, yMm = 20.0, depthInk = TextureInk.COLOR)
                .withInk(foil, InkMode.CMYK_GLOSS)
        val project = EufyMakeExport.project("Deck", page(0.3, color, foil, depth), settings)

        assertEquals(Ink.CmykGloss(), (project.layers[1] as ImageLayer).ink)
        assertEquals(TextureInk.COLOR, (project.layers[2] as TextureLayer).ink)
        val bounds = project.layers.first().bounds
        assertEquals(10.0, bounds.x.millimetres, MM)
        assertEquals(20.0, bounds.y.millimetres, MM)
        assertEquals(210.0, bounds.width.millimetres, MM)
    }

    @Test
    fun `a depth's height is kept within what eufyMake allows`() {
        assertEquals(0.3, EufyMakeExport.textureHeightMm(0.1), MM)
        assertEquals(0.3, EufyMakeExport.textureHeightMm(null), MM)
        assertEquals(1.2, EufyMakeExport.textureHeightMm(1.2), MM)
        assertEquals(2.0, EufyMakeExport.textureHeightMm(5.0), MM)
    }

    @Test
    fun `an upright A4 page fits the bed only where there's room`() {
        assertTrue(EufyMakeExport.fitsBed(page(), EufyMakeSettings()))
        assertTrue(EufyMakeExport.fitsBed(page(), EufyMakeSettings(rotation = Rotation.NONE, xMm = 123.0)))
        assertFalse(EufyMakeExport.fitsBed(page(), EufyMakeSettings(rotation = Rotation.NONE, xMm = 124.0)))
        assertFalse(EufyMakeExport.fitsBed(page(), EufyMakeSettings(yMm = -1.0)))
    }

    @Test
    fun `the written project opens cleanly`() {
        val file = Files.createTempFile("export", ".empf")
        try {
            EufyMakeExport.project("Deck", page(), EufyMakeSettings()).writeTo(file)
            val written = EmpfFile.read(file)
            assertEquals(emptyList(), written.problems())
            assertEquals(3, written.layers.size)
        } finally {
            Files.deleteIfExists(file)
        }
    }

    /** no settings file is written while the settings are the defaults. */
    @Test
    fun `settings are saved only when they aren't the defaults, and read back`() {
        val file = File(Files.createTempDirectory("settings").toFile(), EufyMakeExporter.SETTINGS_FILE)
        EufyMakeSettings().save(file)
        assertFalse(file.exists())

        val changed = EufyMakeSettings(quality = PrintQuality.STANDARD, xMm = 5.5).withInk(foil, InkMode.GLOSS)
        changed.save(file)
        assertEquals(changed, EufyMakeSettings.load(file))
        assertFalse(file.readText().contains("material"), "settings at their defaults are left out")

        EufyMakeSettings().save(file)
        assertFalse(file.exists(), "going back to the defaults removes the file")
    }

    @Test
    fun `a tag set back to its default ink isn't remembered`() {
        val settings = EufyMakeSettings().withInk(white, InkMode.CMYK)
        assertEquals(InkMode.CMYK, settings.inkFor(white))
        assertEquals(EufyMakeSettings(), settings.withInk(white, InkMode.WHITE))
    }

    @Test
    fun `settings that can't be read fall back to the defaults`() {
        val file = File(Files.createTempDirectory("settings").toFile(), EufyMakeExporter.SETTINGS_FILE)
        file.writeText("material=STONE\nx=far\nink.white=SPARKLE\nquality=DRAFT\n")
        assertEquals(EufyMakeSettings(quality = PrintQuality.DRAFT), EufyMakeSettings.load(file))
    }

    private companion object {
        const val MM = 0.01
    }
}
