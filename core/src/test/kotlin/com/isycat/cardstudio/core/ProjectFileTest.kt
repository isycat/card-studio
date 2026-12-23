package com.isycat.cardstudio.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ProjectFileTest {
    private val project =
        ProjectFile(
            version = ProjectFile.CURRENT_VERSION,
            page = PageEntry("A4", 210.0, 297.0),
            spacing = SpacingEntry(67.5, 92.9, SpacingMode.PERIOD, xFormula = "63.5+4"),
            anchor = Anchor(AxisAnchor.START, AxisAnchor.CENTER),
            customTags = listOf("Gold foil"),
            cards =
            listOf(
                CardEntry(
                    listOf(
                        LayerEntry("Color", "art/mewtwo.png", 4000, 5600),
                        LayerEntry("Gold foil", "D:/workspace/cards/foil.png", 4000, 5600, tagSetByUser = true),
                    ),
                ),
            ),
        )

    @Test
    fun `a project survives a round trip through yaml`() {
        val text = ProjectCodec.encode(project)
        assertTrue(text.startsWith("version: 1"), text)
        assertEquals(project, ProjectCodec.decode(text))
    }

    /** sums typed into fields are kept "in the saved project file" so their parts can be changed. */
    @Test
    fun `formulas are saved beside their values and left out when there are none`() {
        val text = ProjectCodec.encode(project)
        assertTrue("xFormula: \"63.5+4\"" in text, text)
        assertTrue("yFormula" !in text && "widthFormula" !in text, text)
    }

    @Test
    fun `unknown keys from a later minor change are ignored`() {
        val text = ProjectCodec.encode(project) + "\npreview:\n  zoom: 2.0\n"
        assertEquals(project, ProjectCodec.decode(text))
    }

    @Test
    fun `a project from a newer app is refused with a clear message`() {
        val text = ProjectCodec.encode(project.copy(version = ProjectFile.CURRENT_VERSION + 1))
        val error = assertFailsWith<IllegalArgumentException> { ProjectCodec.decode(text) }
        assertTrue("newer cardSTUDIO" in error.message.orEmpty())
    }

    @Test
    fun `files inside the project folder are stored relative, others absolute`() {
        val dir = File("/cards/projects").absoluteFile
        assertEquals("art/a.png", ProjectCodec.pathFor(File(dir, "art/a.png"), dir))
        assertEquals(File("/cards/art/b.png").absoluteFile.invariantSeparatorsPath, ProjectCodec.pathFor(File("/cards/art/b.png"), dir))
        assertEquals(File(dir, "art/a.png"), ProjectCodec.fileFor("art/a.png", dir))
    }
}
