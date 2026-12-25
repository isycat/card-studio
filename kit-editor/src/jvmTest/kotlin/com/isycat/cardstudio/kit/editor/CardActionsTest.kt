package com.isycat.cardstudio.kit.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import com.isycat.cardstudio.generator.CardSheet
import com.isycat.cardstudio.generator.GeneratorCard
import com.isycat.cardstudio.generator.GeneratorHost
import com.isycat.cardstudio.generator.GeneratorLayer
import com.isycat.cardstudio.generator.GeneratorMenuItem
import com.isycat.cardstudio.kit.card.CardFiles
import com.isycat.cardstudio.kit.dev.useComposeGraphics
import com.isycat.cardstudio.kit.editor.CardActions.Companion.moved
import com.isycat.cardstudio.kit.pictures.PictureSources
import com.isycat.cardstudio.kit.platform.Received
import com.isycat.cardstudio.kit.ui.PicturePlace
import com.isycat.compose.ui.FileTypeFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.Image as SkiaImage

class CardActionsTest {
    @BeforeTest
    fun graphics() = useComposeGraphics()

    // A card is its name and the pictures it names, kept in a file as lines.
    private data class Card(val name: String, val art: List<String> = emptyList())

    private object Lines : PictureSources(), CardFiles<Card> {
        override fun read(file: File) = file.readLines().let { Card(it.first(), it.drop(1)) }

        override fun write(card: Card, file: File) = file.writeText((listOf(card.name) + card.art).joinToString("\n"))

        override fun withWholePaths(card: Card, cardDir: File) = card

        override fun encode(card: Card) = (listOf(card.name) + card.art).joinToString("\n")

        override fun decode(text: String) = text.lines().let { Card(it.first(), it.drop(1)) }
    }

    private class Store : PictureStore<Card>(Lines) {
        override fun sources(card: Card) = card.art

        override fun rename(card: Card, renames: Map<String, String>) = card.copy(art = card.art.map { renames[it] ?: it })

        override fun without(card: Card, sources: Set<String>) = card.copy(art = card.art - sources)

        override fun stored(src: String): SkiaImage? = runCatching { SkiaImage.makeFromEncoded(File(src).readBytes()) }.getOrNull()

        override fun forgetStored(source: String) = Unit
    }

    // A game whose cards are `.card` files, and that imports a card's name from `.txt` files and from text saying "card:".
    // What a shell offers: the status bar, and nothing else.
    private class Host : GeneratorHost {
        var status = "Ready"

        override fun showStatus(message: String) {
            status = message
        }

        override val configDir: File? = null
        override val sheet: CardSheet? = null

        override fun writeCardFile(file: File, card: GeneratorCard) = error("Not used here")
    }

    private class Actions(private val document: CardDocument<Card>, host: GeneratorHost) :
        CardActions<Card>(document, host, CoroutineScope(Dispatchers.Unconfined)) {
        val received = mutableListOf<String>()

        override val cardFiles = FileTypeFilter("Cards", "card")
        override val importedFiles = FileTypeFilter("Text cards", "txt")

        override fun starter() = Card("New")

        override val generatorId = "com.example.cards"

        override fun canImport(text: String) = text.startsWith("card:")

        override fun importText(text: String, fileName: String?) = document.openImported(Card(text.substringAfter(':').trim()), emptyMap())

        override val pictureLayers =
            object : PictureLayers<Card> {
                override fun count(card: Card) = card.art.size

                override fun added(card: Card, sources: List<String>) = card.copy(art = card.art + sources)

                override fun removed(card: Card, index: Int) = card.copy(art = card.art.filterIndexed { i, _ -> i != index })

                override fun moved(card: Card, from: Int, to: Int) = card.copy(art = card.art.moved(from, to))

                override fun withSource(card: Card, index: Int, source: String) =
                    card.copy(art = card.art.mapIndexed { i, old -> if (i == index) source else old })

                override fun placeOf(card: Card, index: Int): PicturePlace? = null

                override fun placed(card: Card, index: Int, place: PicturePlace) = card
            }

        override fun exported(): ExportedCard? = null

        // A card for the sheet is one layer, named after the card, its picture a pixel.
        override fun sheetCardsOf(card: Card): List<ExportedCard> = listOf(
            object : ExportedCard {
                override suspend fun png() = error("Not used here")

                override suspend fun layers() = error("Not used here")

                override suspend fun sheetCard(source: String?) =
                    GeneratorCard(card.name, listOf(GeneratorLayer("Color", ImageBitmap(1, 1), source)))
            },
        )

        override fun receiveText(text: String) = received.add(text)

        override fun suggestedName() = fileNameFor(document.card?.name.orEmpty())
    }

    private val dir = Files.createTempDirectory("cards").toFile()
    private val host = Host()
    private val document = CardDocument(PluginPrefs(File(dir, PluginPrefs.FILE_NAME)), Store(), Lines)
    private val actions = Actions(document, host)

    @AfterTest
    fun tidy() {
        dir.deleteRecursively()
    }

    private fun file(name: String, text: String = "") = File(dir, name).apply { writeText(text) }

    private fun files(vararg files: File) = object : Transferable {
        override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)

        override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.javaFileListFlavor

        override fun getTransferData(flavor: DataFlavor) = files.toList()
    }

    private fun image(image: BufferedImage) = object : Transferable {
        override fun getTransferDataFlavors() = arrayOf(DataFlavor.imageFlavor)

        override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.imageFlavor

        override fun getTransferData(flavor: DataFlavor) = image
    }

    /** Replace picture… opened the picker, and then nothing; now it says what happened. */
    @Test
    fun `a picked picture is used and said so, and one that can't be read is said so and left out`() {
        document.newCard(Card("Mew", listOf("old.png")))
        val picture = File(dir, "new.png").apply {
            javax.imageio.ImageIO.write(BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", this)
        }
        actions.usePicked(picture) { source -> document.edit { it.copy(art = listOf(source)) } }
        assertEquals(Card("Mew", listOf(Lines.pathFor(picture))), document.card)
        assertEquals("Using new.png", host.status)

        actions.usePicked(file("notes.png", "not a picture")) { source -> document.edit { it.copy(art = listOf(source)) } }
        assertEquals(Card("Mew", listOf(Lines.pathFor(picture))), document.card)
        assertTrue(host.status.startsWith("Couldn't use notes.png: it isn't a picture"), host.status)
    }

    /** web addresses work with the add picture features: pasted, or dropped from another page. */
    @Test
    fun `a web address pasted or dropped is a picture, after the game's own imports have had their look`() {
        actions.paste { Received(text = " https://example.com/art/mew.png\n") }
        assertEquals(Card("New", listOf("https://example.com/art/mew.png")), document.card)

        actions.paste { Received(text = "card: Raichu") }
        actions.answer(UnsavedChoice.DISCARD)
        assertEquals(Card("Raichu"), document.card)

        actions.paste { Received(text = "https://example.com/a page with words") }
        assertEquals(listOf("https://example.com/a page with words"), actions.received)
        assertEquals(Card("Raichu"), document.card)
    }

    /** Copy link carries the card, but the user's own pictures don't fit in a link. */
    @Test
    fun `a card's link leaves the user's own pictures out and opens as the same card`() {
        document.newCard(Card("Mew", listOf("C:/art/mine.png", "https://example.com/mew.png")))
        val link = assertNotNull(actions.link("https://example.web.app/"))
        assertTrue(link.leftOut)
        val linked = assertNotNull(CardLinks.read(link.address.substringAfter('#')))
        assertEquals("com.example.cards", linked.generatorId)
        assertEquals(Card("Mew", listOf("https://example.com/mew.png")), Lines.decode(linked.card))

        // It opens beside the card open, unsaved as that is, which stays as it was.
        actions.openLinked(Lines.decode(linked.card))
        assertNull(actions.question)
        assertEquals(Card("Mew", listOf("https://example.com/mew.png")), document.card)
        assertEquals(Card("Mew", listOf("C:/art/mine.png", "https://example.com/mew.png")), document.cards.first().card)
        assertEquals("Opened the card from the link", host.status)
    }

    /**
     * paste works in the browser too. There what's pasted arrives by itself and is read with
     * paste(read), as here; on the desktop the paste key reads the clipboard itself and is used up.
     */
    @Test
    fun `what's pasted is taken as the clipboard is, and the desktop's paste key is used up`() {
        actions.paste { Received(text = "card: Mew") }
        assertEquals(Card("Mew"), document.card)
        actions.paste { Received(text = "just words") }
        assertEquals(listOf("just words"), actions.received)
        actions.paste { null }
        assertEquals("Nothing to paste", actions.problem?.title)
        assertTrue(actions.pasteKey())
    }

    /** "tabs still get replaced when opening/creating new"; each card opens beside the others. */
    @Test
    fun `a file opens by what it is, each card beside the others`() {
        val pika = file("pika.card", "Pikachu")
        actions.openFile(pika)
        assertEquals(Card("Pikachu"), document.card)

        actions.openFile(file("art.png"))
        assertEquals(1, document.card?.art?.size)
        assertTrue(document.dirty)

        actions.drop(files(file("raichu.txt", "card: Raichu"), file("mew.card", "Mew")))
        assertNull(actions.question, "nothing is lost, so nothing is asked")
        assertEquals(listOf("pika", "Untitled card", "mew"), actions.documents.map { it.name })
        assertEquals(listOf(true, true, false), actions.documents.map { it.unsaved })
        assertEquals(Card("Mew"), document.card)

        actions.openFile(pika)
        assertEquals(3, document.cards.size, "a card that's open isn't opened again")
        assertEquals("pika", document.title)
        assertEquals(1, document.card?.art?.size, "and its unsaved work is as it was")

        actions.openFile(file("notes.doc"))
        assertEquals("Couldn't open notes.doc", actions.problem?.title)
        // A card for the print sheet: its printed layers, not the card, so it says what it is and what to open.
        actions.openFile(file("pika.cscard"))
        assertEquals("pika.cscard is a card for the print sheet", actions.problem?.title)
        assertTrue(actions.problem?.detail.orEmpty().contains(".card file"))
    }

    @Test
    fun `new cards open beside the others, each with its own undo`() {
        actions.newCard()
        document.edit("name") { it.copy(name = "Pikachu") }
        actions.newCard()
        document.edit("name") { it.copy(name = "Raichu") }
        val (pikachu, raichu) = document.cards
        assertEquals(raichu.id, actions.frontDocument)

        actions.showDocument(pikachu.id)
        assertEquals("Pikachu", document.card?.name)
        document.undo()
        assertEquals("New", document.card?.name)
        assertEquals("Raichu", raichu.card?.name, "each card has its own undo")
        assertTrue(raichu.dirty)
    }

    /**
     * the card plugins' file menu and undo are the kit's.
     */
    @Test
    fun `the file menu offers what the card allows, and undo follows the card in front`() {
        document.newCard(actions.starter(), blank = true)
        val fresh = actions.menuItems().associateBy { it.label }
        assertFalse(fresh.getValue("Close card").enabled, "the blank card the editor starts with isn't closed")
        assertFalse("Send to sheet" in fresh, "there's no sheet here")
        assertEquals("Export .card…", fresh.keys.single { it.startsWith("Export .card") })

        document.edit("name") { it.copy(name = "Mew") }
        assertTrue(actions.menuItems().single { it.label == "Close card" }.enabled)
        assertTrue(actions.history.canUndo)
        actions.history.undo()
        assertEquals(Card("New"), document.card)
        assertTrue(actions.history.canRedo)
        assertEquals(
            listOf("Frames folder…"),
            actions.menuItems(
                listOf(
                    GeneratorMenuItem("Frames folder…", {
                    }),
                ),
            ).takeLast(1).map { it.label },
        )
    }

    /**
     * "tabs still get replaced when opening/creating new". New card always adds a card, even beside
     * the blank one the editor starts with; only opening a card takes that one's place.
     */
    @Test
    fun `new card on a fresh editor gives two cards`() {
        document.newCard(actions.starter(), blank = true)
        val blank = document.front
        actions.newCard()
        assertEquals(2, document.cards.size)
        assertEquals(blank, document.cards.first(), "the blank card stays")
        assertTrue(document.front !== blank, "the new one is in front")
    }

    @Test
    fun `closing a card asks about its unsaved work, and closing the last leaves none open`() {
        actions.newCard()
        document.edit("name") { it.copy(name = "Pikachu") }
        actions.newCard()
        val pikachu = document.cards.first()

        actions.closeCard()
        assertEquals("Untitled card", actions.question?.title)
        actions.answer(UnsavedChoice.CANCEL)
        assertEquals(2, document.cards.size, "nothing closes until there's an answer")
        actions.closeCard()
        actions.answer(UnsavedChoice.DISCARD)
        assertEquals(listOf(pikachu), document.cards)
        assertEquals(pikachu, document.front)

        // closing a tab reopened it at once as a blank card.
        actions.closeDocument(pikachu.id)
        assertNull(document.card)
        assertEquals(emptyList(), actions.documents)
        assertNull(actions.frontDocument)

        actions.newCard()
        assertEquals(Card("New"), document.cards.single().card, "a new card takes the empty place")
    }

    /** a card plugin's generator gives the kit's cards to cardSTUDIO without code of its own. */
    @Test
    fun `a card editor's generator has its cards as its documents`() {
        val generator =
            object : CardEditorGenerator {
                override val id = "com.example.cards"
                override val title = "Cards"
                override val cardActions = actions

                @Composable
                override fun Icon() = Unit

                @Composable
                override fun Content(host: GeneratorHost) = Unit
            }
        assertEquals(emptyList(), generator.documents)
        assertNull(generator.documentName)
        val pika = file("pika.card", "Pikachu")
        val mew = file("mew.card", "Mew")
        listOf(pika, mew).forEach { card ->
            actions.openFile(card)
            document.edit("name") { it.copy(name = it.name + "!") }
        }

        assertEquals(listOf("pika", "mew"), generator.documents.map { it.name })
        assertEquals(document.front.id, generator.frontDocument)
        assertEquals("mew", generator.documentName)
        assertTrue(generator.hasUnsavedChanges)
        generator.showDocument(generator.documents.first().id)
        assertEquals("pika", document.title)

        assertTrue(runBlocking { generator.saveChanges() })
        assertFalse(generator.hasUnsavedChanges)
        assertEquals(listOf("Pikachu!", "Mew!"), listOf(pika, mew).map { it.readLines().first() })
        generator.closeDocument(generator.documents.first().id)
        assertEquals(listOf("mew"), generator.documents.map { it.name })

        // picking the editor on the new tab screen starts a new card, a tab of its own, just as a
        // new editor starts: blank, with nothing to save, and the start prompt (with the recent cards) over it.
        generator.newDocument()
        assertEquals(listOf("mew", "Untitled card"), generator.documents.map { it.name })
        assertEquals(document.front.id, generator.frontDocument)
        assertEquals(Card("New"), document.card)
        assertTrue(document.fresh, "the start prompt shows over a fresh card")
        assertFalse(document.dirty)
        assertFalse(generator.documents.last().unsaved)
    }

    @Test
    fun `a card the shell closes is saved first when asked, in front`() {
        val file = file("pika.card", "Pikachu")
        actions.openFile(file)
        document.edit("name") { it.copy(name = "Pika") }
        val pika = document.front
        actions.newCard()

        assertTrue(runBlocking { actions.saveDocument(pika.id) })
        assertFalse(pika.dirty)
        assertEquals("Pika", file.readLines().first())
        assertEquals(pika, document.front)
        actions.closeDocument(pika.id)
        assertEquals(listOf("Untitled card"), actions.documents.map { it.name }, "the new card it was beside")
    }

    /** the card plugins' picture list actions are the kit's. */
    @Test
    fun `pictures are restacked, removed and deleted through the picture stack, keeping the pick`() {
        actions.newCard()
        document.edit { it.copy(art = listOf("a", "b", "c")) }
        document.picked = "art:0"

        actions.restackPicture(0, 1)
        assertEquals(listOf("b", "a", "c"), document.card?.art)
        assertEquals("art:1", document.picked, "the picked picture stays picked")
        actions.restackPicture(1, 5)
        assertEquals(listOf("b", "c", "a"), document.card?.art, "moved no further than the top")

        actions.removePicture(0)
        assertEquals(listOf("c", "a"), document.card?.art)
        document.picked = "art:1"
        assertTrue(actions.deletePicked())
        assertEquals(listOf("c"), document.card?.art)
        assertNull(document.picked)
        document.picked = "name"
        assertFalse(actions.deletePicked(), "only a picture is deleted")
    }

    @Test
    fun `pasted text is imported when it's a card, else offered to the game`() {
        actions.drop(StringSelection("card: Mew"))
        assertEquals(Card("Mew"), document.card)
        actions.drop(StringSelection("Weakness: fire"))
        assertEquals(listOf("Weakness: fire"), actions.received)
        assertNull(actions.problem)
    }

    @Test
    fun `reloading says which pictures are missing, and pasted ones aren't read again`() {
        document.newCard(Card("Mew"))
        actions.drop(image(BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)))
        assertTrue(document.pictures.isPending(document.card?.art.orEmpty().single()))
        actions.reloadPictures()
        assertTrue(host.status.startsWith("No pictures to reload"))

        val gone = File(dir, "gone.png")
        document.edit { it.copy(art = it.art + Lines.pathFor(gone)) }
        actions.reloadPictures()
        assertEquals("Couldn't find a picture", actions.problem?.title)
        assertTrue(actions.problem?.detail.orEmpty().startsWith(gone.absolutePath))

        actions.problem = null
        actions.reloadPicture(Lines.pathFor(file("here.png")))
        assertEquals("Reloaded here.png", host.status)
    }

    @Test
    fun `file names from card names keep their words and lose what files can't have`() {
        assertEquals("Pikachu ex", CardActions.fileNameFor("  Pikachu   ex "))
        assertEquals("AC DC", CardActions.fileNameFor("A/C: D?C"))
        assertEquals("card", CardActions.fileNameFor("<>"))
        assertEquals(listOf("b", "c", "a"), with(CardActions) { listOf("a", "b", "c").moved(0, 2) })
    }

    /** "i can't drag a ptcgcard, etc. into a sheet". The sheet draws a card file without opening it. */
    @Test
    fun `a card file is drawn for the sheet without being opened, its file the layers' source`() {
        val card = file("pikachu.card", "Pikachu")
        val sent = runBlocking { actions.sheetCards(card) }
        assertEquals(listOf("Pikachu"), sent.map { it.name })
        assertEquals(listOf(card.absolutePath), sent.single().layers.map { it.source })
        assertNull(document.card, "nothing opened in the editor")
    }
}
