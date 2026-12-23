package com.isycat.cardstudio.io

import com.isycat.cardstudio.CardLayer
import com.isycat.cardstudio.Measure
import com.isycat.cardstudio.Project
import com.isycat.cardstudio.core.Anchor
import com.isycat.cardstudio.core.AxisAnchor
import com.isycat.cardstudio.core.CardSize
import com.isycat.cardstudio.core.Fill
import com.isycat.cardstudio.core.ImageLoader
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.LayerSettings
import com.isycat.cardstudio.core.LayerTag
import com.isycat.cardstudio.core.PageFrame
import com.isycat.cardstudio.core.Spacing
import com.isycat.cardstudio.core.SpacingMode
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ProjectIoTest {
    private val dir = Files.createTempDirectory("project").toFile()

    private fun png(name: String) = File(dir, name).also {
        it.parentFile.mkdirs()
        ImageIO.write(BufferedImage(20, 28, BufferedImage.TYPE_INT_ARGB), "png", it)
    }

    @Test
    fun `a saved project opens with the same cards, tags and settings`() {
        val art = ImageLoader.load(png("art/a.png"))
        val pasted = LayerImage(ImageSource.Pasted(), BufferedImage(20, 28, BufferedImage.TYPE_INT_ARGB))
        val foil = LayerTag("Foil")
        val project =
            Project(
                PageFrame.US_LETTER,
                Spacing(2.0, 4.0, SpacingMode.BETWEEN),
                Anchor(AxisAnchor.START, AxisAnchor.END),
                listOf(foil),
                listOf(
                    listOf(CardLayer(art, LayerTag.COLOR), CardLayer(pasted, foil, tagSetByUser = true)),
                    listOf(CardLayer(art, LayerTag.COLOR)),
                ),
                mapOf(Measure.SPACING_Y to "1.5 + 2.5", Measure.FILL_MARGIN to "1 + 0.5"),
                cardSizes = listOf(CardSize(10, 14), null),
                fill = Fill(1.5),
            )
        val file = File(dir, "deck.cshproj")

        val replaced = ProjectIo.write(project, file)
        val opened = ProjectIo.read(file)

        val pastedFile = (replaced.getValue(pasted).source as ImageSource.FromFile).file
        assertEquals(File(dir, "deck-images/pasted-1.png").absoluteFile, pastedFile.absoluteFile)
        assertTrue("file: \"art/a.png\"" in file.readText(), "files in the project's folder are stored relative")
        assertEquals(emptyList(), opened.failures)
        with(opened.project) {
            assertEquals(project.frame, frame)
            assertEquals(project.spacing, spacing)
            assertEquals(project.anchor, anchor)
            assertEquals(project.formulas, formulas)
            assertEquals(project.cardSizes, cardSizes)
            assertEquals(project.fill, fill)
            assertEquals(listOf(foil), customTags)
            assertEquals(listOf(listOf(LayerTag.COLOR, foil), listOf(LayerTag.COLOR)), cards.map { card -> card.map { it.tag } })
            assertEquals(listOf(false, true), cards[0].map { it.tagSetByUser })
            assertIs<ImageSource.FromFile>(cards[0][1].image.source, "a pasted image reopens from the file it was saved to")
            assertTrue(cards[0][0].image === cards[1][0].image, "an image used twice is loaded once")
        }
    }

    /** Projects are .cshproj since 2026-10-23 (isycat); the ones saved before as .chproj keep opening, and save as .cshproj. */
    @Test
    fun `projects saved as chproj, before the rename, still open, and are saved again as cshproj`() {
        val pasted = LayerImage(ImageSource.Pasted(), BufferedImage(20, 28, BufferedImage.TYPE_INT_ARGB))
        val old = File(dir, "Deck.CHPROJ")
        ProjectIo.write(
            Project(PageFrame.A4, Spacing.DEFAULT, Anchor.DEFAULT, emptyList(), listOf(listOf(CardLayer(pasted, LayerTag.COLOR)))),
            old,
        )

        assertTrue(ProjectIo.isProject(old))
        assertFalse(ProjectIo.savesInPlace(old), "Save doesn't write over it as a .chproj")
        val opened = ProjectIo.read(old)
        val saved = File(dir, ProjectIo.saveName(old))
        ProjectIo.write(opened.project, saved)

        assertEquals(emptyList(), opened.failures)
        assertEquals("Deck.cshproj", saved.name)
        assertTrue(ProjectIo.isProject(saved))
        assertTrue(ProjectIo.savesInPlace(saved))
        assertEquals(ProjectIo.pastedDir(old), ProjectIo.pastedDir(saved), "both keep their pasted images in Deck-images")
        assertEquals(emptyList(), ProjectIo.read(saved).failures)
        assertFalse(ProjectIo.isProject(File(dir, "Deck.png")))
    }

    @Test
    fun `a missing image keeps its slot and can be reloaded later`() {
        val art = png("gone.png")
        val file = File(dir, "deck.cshproj")
        ProjectIo.write(
            Project(
                PageFrame.A4,
                Spacing.DEFAULT,
                Anchor.DEFAULT,
                emptyList(),
                listOf(listOf(CardLayer(ImageLoader.load(art), LayerTag.COLOR))),
            ),
            file,
        )
        art.delete()

        val opened = ProjectIo.read(file)

        assertEquals(1, opened.failures.size)
        val image = opened.project.cards[0][0].image
        assertTrue(image.missing)
        assertEquals(20, image.size.widthPx)
        png("gone.png")
        assertFalse(ImageLoader.reload(image).missing)
    }

    private fun project(vararg images: LayerImage) =
        Project(PageFrame.A4, Spacing.DEFAULT, Anchor.DEFAULT, emptyList(), images.map { listOf(CardLayer(it, LayerTag.COLOR)) })

    @Test
    fun `an image from a card file is saved beside the project, and still reloads from its source`() {
        val source = png("elsewhere/absol.png")
        val fromCard =
            LayerImage(
                ImageSource.FromFile(source),
                BufferedImage(20, 28, BufferedImage.TYPE_INT_ARGB).apply {
                    setRGB(1, 1, -1)
                },
                stored = null,
            )
        val file = File(dir, "deck.cshproj")

        val replaced = ProjectIo.write(project(fromCard), file)
        val opened = ProjectIo.read(file).project.cards[0][0].image

        val copy = File(dir, "deck-images/absol-1.png").absoluteFile
        assertEquals(copy, replaced.getValue(fromCard).stored?.absoluteFile)
        assertTrue("source: \"elsewhere/absol.png\"" in file.readText())
        assertEquals(ImageSource.FromFile(source.absoluteFile), opened.source)
        assertEquals(copy, opened.stored?.absoluteFile)
        assertEquals(-1, opened.image.getRGB(1, 1), "the card file's pixels, not the source's")
        assertEquals(0, ImageLoader.reload(opened).image.getRGB(1, 1), "reloading reads the source")
    }

    @Test
    fun `a web image is saved beside the project and keeps its address`() {
        val web =
            LayerImage(
                ImageSource.FromWeb("https://example.com/cards/Gold%20foil.png?size=full"),
                BufferedImage(20, 28, BufferedImage.TYPE_INT_ARGB),
            )
        val file = File(dir, "deck.cshproj")

        ProjectIo.write(project(web), file)
        val opened = ProjectIo.read(file).project.cards[0][0].image

        assertEquals("Gold foil.png", web.source.label)
        assertEquals(web.source, opened.source)
        assertEquals(File(dir, "deck-images/Gold foil-1.png").absoluteFile, opened.stored?.absoluteFile)
        assertTrue(opened.canReload)
    }

    /** layer settings, for each tag and each card's layers, and the layer order are stored in the project. */
    @Test
    fun `layer settings and the layer order are saved, defaults left out`() {
        val art = ImageLoader.load(png("art.png"))
        val white = ImageLoader.load(png("white.png"))
        val foil = LayerTag("Gold foil")
        val project =
            Project(
                PageFrame.A4,
                Spacing.DEFAULT,
                Anchor.DEFAULT,
                listOf(foil),
                listOf(
                    listOf(
                        CardLayer(white, LayerTag.WHITE, settings = LayerSettings(dither = false)),
                        CardLayer(art, LayerTag.COLOR),
                        CardLayer(art, LayerTag.COLOR, settings = LayerSettings(opacity = 0.4, ditherDotMm = 0.2, dither = true)),
                    ),
                ),
                layerOrder = listOf("White", "Color", "Overlay", "Gold foil", "Depth"),
                tagSettings = mapOf(LayerTag.WHITE to LayerSettings(ditherDotMm = 0.15), foil to LayerSettings(opacity = 0.7)),
            )
        val file = File(dir, "deck.cshproj")

        ProjectIo.write(project, file)
        val text = file.readText()
        val opened = ProjectIo.read(file).project

        assertEquals(project.layerOrder, opened.layerOrder)
        assertEquals(project.tagSettings, opened.tagSettings)
        assertEquals(listOf(foil), opened.customTags)
        assertEquals(project.cards[0].map { it.settings }, opened.cards[0].map { it.settings })
        assertEquals(2, Regex("settings:").findAll(text).count(), "a layer at its defaults has no settings: $text")
        assertFalse("depthMm" in text, "settings at their defaults aren't written")
    }
}
