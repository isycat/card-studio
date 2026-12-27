package com.isycat.cardstudio.kit.editor

import com.isycat.cardstudio.kit.card.CardFiles
import com.isycat.cardstudio.kit.testing.TestProgram
import com.isycat.cardstudio.kit.testing.useComposeGraphics
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import toolkit.files.systemFiles
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CardDocumentTest {
    private val dir = Files.createTempDirectory("cards").toFile()

    @BeforeTest
    fun graphics() = useComposeGraphics()

    @AfterTest
    fun tidy() {
        dir.deleteRecursively()
    }

    private fun path(name: String) = FilePath.of(File(dir, name).path)

    private fun document(card: TestCard) =
        CardDocument(CardStart(card, FilePath.of("Untitled card.card"), untitled = true, saved = true), TestStore(), TestFiles)

    private fun CardDocument<TestCard>.save(file: FilePath) = runBlocking {
        val taken = snapshot()
        taken.write(systemFiles, file)
        taken.savedAs(file)
    }

    @Test
    fun `quick edits to one field are one undo step, and a new card has nothing to save`() {
        val document = document(TestCard(""))
        assertFalse(document.dirty)
        "Pika".forEach { c -> document.edit("name") { it.copy(name = it.name + c) } }
        document.edit("art") { it.copy(art = listOf("a.png")) }
        assertTrue(document.dirty)
        document.history.undo()
        assertEquals(TestCard("Pika"), document.card)
        document.history.undo()
        assertEquals(TestCard(""), document.card)
        assertFalse(document.dirty)
        document.history.redo()
        assertEquals(TestCard("Pika"), document.card)
    }

    @Test
    fun `saving writes pasted pictures beside the card, and undo never brings their old names back`() {
        val document = document(TestCard("Pika"))
        val pasted = document.pictures.addPending("art.png", byteArrayOf(1, 2, 3))
        document.edit("art") { it.copy(art = listOf(pasted)) }
        document.edit("name") { it.copy(name = "Pikachu") }
        document.save(path("pikachu.card"))
        val written = path("pikachu-art/art.png").let(TestFiles::pathFor)
        assertEquals(TestCard("Pikachu", listOf(written)), document.card)
        assertTrue(File(written).isFile)
        assertFalse(document.dirty)
        assertEquals("pikachu", document.title)
        document.history.undo()
        assertEquals(TestCard("Pika", listOf(written)), document.card)
        assertTrue(document.dirty)
    }

    @Test
    fun `a card changed while it was being written still has that change to save`() {
        val document = document(TestCard("Pika"))
        val taken = document.snapshot()
        document.edit("name") { it.copy(name = "Pikachu") }
        runBlocking { taken.write(systemFiles, path("pika.card")) }
        taken.savedAs(path("pika.card"))
        assertEquals("Pikachu", document.card.name)
        assertTrue(document.dirty)
        assertEquals("Pika", File(dir, "pika.card").readText())
    }

    @Test
    fun `a copy with its pictures inside opens anywhere`() {
        File(dir, "art.png").writeBytes(byteArrayOf(4, 5, 6))
        val document = document(TestCard("Pika"))
        val pasted = document.pictures.addPending("paste.webp", byteArrayOf(1, 2, 3))
        val card = TestCard("Pika", listOf(path("art.png").let(TestFiles::pathFor), pasted, "https://example.com/foil.png", "missing.png"))
        assertEquals(
            listOf("data:image/png;base64,BAUG", "data:image/webp;base64,AQID", "https://example.com/foil.png", "missing.png"),
            runBlocking { document.pictures.withPicturesInside(card) }.art,
        )
    }

    @Test
    fun `a crash copy keeps pasted pictures, and doesn't count as a save`() {
        val document = document(TestCard("Pika"))
        val pasted = document.pictures.addPending("art.png", byteArrayOf(1, 2, 3))
        document.edit { it.copy(art = listOf(pasted)) }
        val copy = document.crashCopy()
        runBlocking { copy.write(systemFiles, path("copy")) }
        copy.savedAs(path("copy"))
        assertEquals("Pika\ndata:image/png;base64,AQID", File(dir, "copy").readText())
        assertTrue(document.dirty && document.untitled)
    }

    @Test
    fun `a game that edits a part at a time says how an edit applies`() {
        val start = CardStart(TestCard("Pika", listOf("front.png", "back.png")), FilePath.of("x.card"), untitled = false)
        val halves = object : CardDocument<TestCard>(start, TestStore(), TestFiles) {
            override fun applied(card: TestCard, change: (TestCard) -> TestCard, whole: Boolean, key: Any?): Pair<TestCard, Any?> {
                if (whole) return change(card) to key
                return card.copy(art = card.art.dropLast(1) + change(TestCard(card.art.last())).name) to "second:$key"
            }
        }
        halves.edit("name") { it.copy(name = "other.png") }
        assertEquals(TestCard("Pika", listOf("front.png", "other.png")), halves.card)
        halves.edit("name", whole = true) { it.copy(name = "Raichu") }
        assertEquals("Raichu", halves.card.name)
    }

    @Test
    fun `a card file opens with its pictures' whole paths, and is recovered from its crash copy`() = runBlocking {
        val type = TestType()
        val program = TestProgram()
        File(dir, "pika.card").writeText("Pika\nart/a.png")
        val opened = checkNotNull(type.open(program, path("pika.card")))
        assertFalse(opened.dirty || opened.untitled)
        assertEquals(listOf(path("art/a.png").let(TestFiles::pathFor)), type.sessions.last().editor.card.art)

        File(dir, "copy").writeText("Raichu")
        assertTrue(type.recover(program, path("copy"), path("pika.card")).dirty)
        assertEquals("pika", type.sessions.last().editor.title)

        assertEquals(listOf("Raichu"), type.cards(systemFiles, path("copy")).map { it.name })
        val unreadable = object : CardFiles<TestCard> by TestFiles {
            override fun decode(text: String) = error("No name")
        }
        val broken = TestType(unreadable)
        assertEquals("No name", assertFailsWith<IllegalArgumentException> { broken.cards(systemFiles, path("copy")) }.message)
    }
}
