package com.isycat.cardstudio.kit.editor

import com.isycat.cardstudio.kit.card.CardFiles
import com.isycat.cardstudio.kit.pictures.PictureSources
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.jetbrains.skia.Image as SkiaImage

class CardDocumentTest {
    // A card is its name and the pictures it names, kept in a file as lines.
    private data class Card(val name: String, val art: List<String> = emptyList())

    private object Lines : PictureSources(), CardFiles<Card> {
        override fun read(file: File) = file.readLines().let { Card(it.first(), it.drop(1)) }

        override fun write(card: Card, file: File) = file.writeText((listOf(card.name) + card.art).joinToString("\n"))

        override fun withWholePaths(card: Card, cardDir: File) =
            card.copy(art = card.art.map { if (isFile(it) && !File(it).isAbsolute) pathFor(File(cardDir, it)) else it })

        override fun encode(card: Card) = (listOf(card.name) + card.art).joinToString("\n")

        override fun decode(text: String) = text.lines().let { Card(it.first(), it.drop(1)) }
    }

    private class Store : PictureStore<Card>(Lines) {
        override fun sources(card: Card) = card.art

        override fun rename(card: Card, renames: Map<String, String>) = card.copy(art = card.art.map { renames[it] ?: it })

        override fun without(card: Card, sources: Set<String>) = card.copy(art = card.art - sources)

        override fun stored(src: String): SkiaImage? = null

        override fun forgetStored(source: String) = Unit
    }

    private val dir = Files.createTempDirectory("cards").toFile()
    private val store = Store()
    private val document = CardDocument(PluginPrefs(File(dir, PluginPrefs.FILE_NAME)), store, Lines)

    @AfterTest
    fun tidy() {
        dir.deleteRecursively()
    }

    @Test
    fun `quick edits to one field are one undo step, and a blank card has nothing to save`() {
        document.newCard(Card(""), blank = true)
        assertTrue(document.fresh)
        assertFalse(document.dirty)
        "Pika".forEach { c -> document.edit("name") { it.copy(name = it.name + c) } }
        document.edit("art") { it.copy(art = listOf("a.png")) }
        assertTrue(document.dirty)
        assertFalse(document.fresh)
        document.undo()
        assertEquals(Card("Pika"), document.card)
        document.undo()
        assertEquals(Card(""), document.card)
        document.redo()
        assertEquals(Card("Pika"), document.card)
    }

    @Test
    fun `saving writes pasted pictures beside the card, and undo never brings their old names back`() {
        document.newCard(Card("Pika"))
        val pasted = store.addPending("art.png", byteArrayOf(1, 2, 3))
        document.edit("art") { it.copy(art = listOf(pasted)) }
        document.edit("name") { it.copy(name = "Pikachu") }
        val file = File(dir, "pikachu.card")
        assertEquals(file.absoluteFile, document.save(file).getOrThrow())
        val written = File(dir, "pikachu-art/art.png").absoluteFile.normalize().path
        assertEquals(Card("Pikachu", listOf(written)), document.card)
        assertTrue(File(written).isFile)
        assertFalse(document.dirty)
        assertEquals("pikachu", document.title)
        document.undo()
        assertEquals(Card("Pika", listOf(written)), document.card)

        val reopened = CardDocument(PluginPrefs(File(dir, PluginPrefs.FILE_NAME)), Store(), Lines)
        reopened.open(file).getOrThrow()
        assertEquals(Card("Pikachu", listOf(written)), reopened.card)
        assertEquals(listOf(file.absoluteFile), reopened.prefs.recentCards)
    }

    /**
     * the card creator's own file belongs in the export menu beside .cscard; exported, it carries its
     * pictures so it opens anywhere, and the card stays open as it was.
     */
    @Test
    fun `an exported copy carries the card's pictures, and the card's own file stays as it was`() {
        val art = File(dir, "art.png").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        document.newCard(Card("Pika"))
        val pasted = store.addPending("paste.webp", byteArrayOf(1, 2, 3))
        document.edit("art") { it.copy(art = listOf(art.path, pasted, "https://example.com/foil.png", "missing.png")) }
        val own = File(dir, "pika.card")
        document.save(own).getOrThrow()
        val ownBefore = own.readText()

        val copy = File(dir, "shared/pika.card").apply { parentFile.mkdirs() }
        assertEquals(copy, document.exportCopy(copy).getOrThrow())
        val exported = Lines.read(copy)
        assertEquals(
            listOf("data:image/png;base64,BAUG", "data:image/webp;base64,AQID", "https://example.com/foil.png", "missing.png"),
            exported.art,
        )
        assertEquals(own.absoluteFile, document.file)
        assertEquals(ownBefore, own.readText())
        assertFalse(document.dirty)
    }

    @Test
    fun `closing the card in front brings the next one to the front, and closing the last leaves none`() {
        document.newCard(Card("Pika"))
        document.newCard(Card("Raichu"))
        document.newCard(Card("Mew"))
        val (pika, raichu, mew) = document.cards
        document.show(raichu.id)

        document.close(raichu.id)
        assertEquals(listOf(pika, mew), document.cards)
        assertEquals(mew, document.front, "the one after it")
        document.close(mew.id)
        assertEquals(pika, document.front, "the one before it, when it was last")
        document.close(pika.id)
        assertEquals(null, document.card)
        assertFalse(document.anyDirty)
    }

    @Test
    fun `a game that edits a part at a time says how an edit applies`() {
        val halves =
            object : CardDocument<Card>(PluginPrefs(File(dir, PluginPrefs.FILE_NAME)), store, Lines) {
                var second = false

                override fun applied(card: Card, change: (Card) -> Card, whole: Boolean, key: Any?): Pair<Card, Any?> {
                    if (whole || !second) return change(card) to key
                    return card.copy(art = change(Card(card.art.last())).name.let { card.art.dropLast(1) + it }) to "second:$key"
                }
            }
        halves.newCard(Card("Pika", listOf("front.png", "back.png")))
        halves.second = true
        halves.edit("name") { it.copy(name = "other.png") }
        assertEquals(Card("Pika", listOf("front.png", "other.png")), halves.card)
        halves.edit("name", whole = true) { it.copy(name = "Raichu") }
        assertEquals("Raichu", halves.card?.name)
    }
}
