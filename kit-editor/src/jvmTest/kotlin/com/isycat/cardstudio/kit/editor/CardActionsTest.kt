package com.isycat.cardstudio.kit.editor

import com.isycat.cardstudio.kit.platform.Received
import com.isycat.cardstudio.kit.testing.TestProgram
import com.isycat.cardstudio.kit.testing.useComposeGraphics
import com.isycat.editormodule.extension.EditorDocument
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Surface
import toolkit.files.FilePath
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CardActionsTest {
    private val dir = Files.createTempDirectory("cards").toFile()
    private val program = TestProgram()
    private val session = testSession(program = program)
    private val card = session.editor
    private val actions = session.actions
    private val png = Surface.makeRasterN32Premul(3, 2).makeImageSnapshot().encodeToData()!!.bytes

    @BeforeTest
    fun graphics() = useComposeGraphics()

    @AfterTest
    fun tidy() {
        dir.deleteRecursively()
    }

    private fun file(name: String, bytes: ByteArray = ByteArray(0)): FilePath = FilePath.of(
        File(dir, name).apply {
            writeBytes(bytes)
        }.path,
    )

    private fun settle() = runBlocking { program.settled() }

    @Test
    fun `a picked picture is used and said so, and one that can't be read is said so and left out`() {
        program.picked = listOf(file("old.png", png))
        actions.addPicture()
        settle()
        program.picked = listOf(file("new.png", png))
        actions.replacePicture(0)
        settle()
        val used = listOf(TestFiles.pathFor(program.picked.single()))
        assertEquals(used, card.card.art)
        assertEquals("Using new.png", actions.said)

        program.picked = listOf(file("notes.png", byteArrayOf(1)))
        actions.replacePicture(0)
        settle()
        assertEquals(used, card.card.art)
        assertEquals("Couldn't use notes.png", program.notices.single().text)
    }

    @Test
    fun `a paste is a card to import, a web picture, or the game's text`() {
        actions.paste(Received(text = " https://example.com/art/mew.png\n"))
        assertEquals(listOf("https://example.com/art/mew.png"), card.card.art)

        actions.paste(Received(text = "card: Raichu"))
        assertEquals(2, program.documents.size, "an imported card opens in a tab of its own")
        assertTrue(program.documents.last().dirty)

        actions.paste(Received(text = "https://example.com/a page with words"))
        assertEquals(listOf("https://example.com/a page with words"), actions.received)

        actions.paste(Received())
        assertEquals("Nothing to paste", program.notices.last().text)
    }

    @Test
    fun `dropped card files open in tabs, and dropped pictures go on the card`() {
        val art = file("art.png", png)
        val other = file("mew.card")
        actions.drop(Received(files = listOf(other, art)))
        settle()
        assertEquals(listOf(other), program.opened)
        assertEquals(listOf(TestFiles.pathFor(art)), card.card.art)
        assertEquals("art:0", card.picked)

        actions.drop(Received(pictures = mapOf("page.png" to png)))
        settle()
        assertEquals("page.png", card.card.art.last())
        assertTrue(card.pictures.isPending("page.png"))
    }

    @Test
    fun `the program hands the tab the pictures dropped on it`() {
        val tab = checkNotNull(actions.tab)
        val art = file("red.png", png)
        assertTrue("*.png" in tab.dropPatterns, "${tab.dropPatterns}")
        assertTrue(tab.dropped(listOf(art)))
        settle()
        assertEquals(listOf(TestFiles.pathFor(art)), card.card.art)
    }

    @Test
    fun `new cards open beside this one`() {
        actions.newCard()
        assertEquals(2, program.documents.size)
        assertFalse(program.documents.last().dirty)
        assertTrue(program.documents.last().untitled)
    }

    @Test
    fun `pictures are restacked, removed and deleted, keeping the pick`() {
        card.edit { it.copy(art = listOf("a", "b", "c")) }
        card.picked = "art:0"
        actions.movePicture(0, 1)
        assertEquals(listOf("b", "a", "c"), card.card.art)
        assertEquals("art:1", card.picked, "the picked picture stays picked")
        actions.removePicture(0)
        assertEquals(listOf("a", "c"), card.card.art)
        card.picked = "art:1"
        assertTrue(actions.deletePicked())
        assertEquals(listOf("a"), card.card.art)
        assertNull(card.picked)
        card.picked = "name"
        assertFalse(actions.deletePicked(), "only a picture is deleted")
    }

    @Test
    fun `reloading says which pictures are missing, and pasted ones aren't read again`() {
        actions.drop(Received(pictures = mapOf("page.png" to png)))
        actions.reloadPictures()
        settle()
        assertTrue(actions.said.startsWith("No pictures to reload"))

        val gone = File(dir, "gone.png").path
        card.edit { it.copy(art = it.art + gone) }
        actions.reloadPictures()
        settle()
        assertEquals("Couldn't find a picture", program.notices.single().text)
        assertTrue(program.notices.single().about.startsWith(gone))

        actions.reloadPicture(TestFiles.pathFor(file("here.png", png)))
        settle()
        assertEquals("Reloaded here.png", actions.said)
    }

    @Test
    fun `an export is named after the card, and an export folder is remembered`() {
        card.edit { it.copy(name = "Mew: ex?") }
        program.savedAs = file("out.png")
        actions.exportPng()
        settle()
        assertEquals("Mew ex.png", program.suggested?.name)
        assertEquals("Mew: ex?", File(dir, "out.png").readText())
        assertEquals("Exported out.png", actions.said)
        actions.exportCard()
        settle()
        assertEquals("Mew ex.card", program.suggested?.name)
        assertEquals(FilePath.of(dir.path), program.suggested?.parent)
        assertNull(actions.busy)
    }

    @Test
    fun `sending to the sheet saves the card first, asking where only when it has no file`() {
        card.edit { it.copy(name = "Mew") }
        actions.sendToSheet()
        settle()
        assertEquals(emptyList(), program.sheet, "nothing is sent when no file is chosen")

        program.savedAs = FilePath.of(File(dir, "mew.card").path)
        actions.sendToSheet()
        settle()
        assertEquals(listOf(program.savedAs), program.sheet.toList())
        assertEquals("Mew", File(dir, "mew.card").readText())
        assertFalse(card.dirty)

        card.edit { it.copy(name = "Mewtwo") }
        program.savedAs = null
        actions.sendToSheet()
        settle()
        assertEquals("Mewtwo", File(dir, "mew.card").readText())
        assertEquals(2, program.sheet.size)
    }

    @Test
    fun `the program's menu has the card's own commands`() {
        val tab: EditorDocument = program.documents.single()
        assertEquals(
            listOf(
                "Import…", "Reload pictures", null, "Export PNG…", "Export .psd file…", "Export .afphoto file…",
                "Export .cscard file…", "Export .card file…", "Send to sheet",
            ),
            tab.commands().map { it.label },
        )
    }

    @Test
    fun `file names from card names keep their words and lose what files can't have`() {
        assertEquals("Pikachu ex", CardActions.fileNameFor("  Pikachu   ex "))
        assertEquals("AC DC", CardActions.fileNameFor("A/C: D?C"))
        assertEquals("card", CardActions.fileNameFor("<>"))
        assertEquals(listOf("b", "c", "a"), listOf("a", "b", "c").moved(0, 2))
    }
}
