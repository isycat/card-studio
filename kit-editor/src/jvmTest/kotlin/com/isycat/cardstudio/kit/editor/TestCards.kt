package com.isycat.cardstudio.kit.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.isycat.cardstudio.cards.Card
import com.isycat.cardstudio.cards.CardLayer
import com.isycat.cardstudio.kit.card.CardFiles
import com.isycat.cardstudio.kit.pictures.PictureSources
import com.isycat.cardstudio.kit.testing.TestProgram
import com.isycat.cardstudio.kit.ui.KitIcons
import com.isycat.cardstudio.kit.ui.PanelOrder
import com.isycat.cardstudio.kit.ui.PartFields
import com.isycat.cardstudio.kit.ui.PartMap
import com.isycat.cardstudio.kit.ui.PictureColour
import com.isycat.cardstudio.kit.ui.PicturePlace
import com.isycat.editormodule.extension.DocumentContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import toolkit.files.FilePath
import toolkit.files.FileStore
import toolkit.files.systemFiles

/** A game for the tests: a card is its name and the pictures it names, kept in a `.card` file as lines. */
internal data class TestCard(val name: String, val art: List<String> = emptyList())

internal object TestFiles : PictureSources(), CardFiles<TestCard> {
    override fun withWholePaths(card: TestCard, folder: FilePath) = card.copy(art = card.art.map { wholePath(it, folder) })

    override fun encode(card: TestCard) = (listOf(card.name) + card.art).joinToString("\n")

    override fun decode(text: String) = text.lines().let { TestCard(it.first(), it.drop(1)) }
}

internal class TestStore(scope: CoroutineScope = CoroutineScope(Dispatchers.Unconfined), files: FileStore = systemFiles) :
    PictureStore<TestCard>(TestFiles, files, scope) {
    override fun sources(card: TestCard) = card.art

    override fun rename(card: TestCard, renames: Map<String, String>) = card.copy(art = card.art.map { renames[it] ?: it })

    fun cachedOnly(key: String, bytes: ByteArray) = fetched(key, cached = { bytes }) { error("not fetched") }
}

internal object TestStack : PictureStack<TestCard, String>() {
    override fun layers(card: TestCard) = card.art

    override fun withLayers(card: TestCard, layers: List<String>) = card.copy(art = layers)

    override fun new(source: String) = source

    override fun sourceOf(layer: String) = layer

    override fun withSource(layer: String, source: String) = source

    override fun placeOf(layer: String) = PicturePlace(1.0, 0.0, 0.0, 0.0, 1.0, false)

    override fun placed(layer: String, place: PicturePlace) = layer

    override fun colourOf(layer: String) = PictureColour()

    override fun coloured(layer: String, colour: PictureColour) = layer
}

/** Imports a card's name from `.txt` files and from text that starts "card:". */
internal open class TestType(override val codec: CardFiles<TestCard> = TestFiles) : CardEditorType<TestCard>() {
    override val id = "com.example.cards"
    override val name = "Test cards"
    override val icon = KitIcons.Picture
    override val extensions = listOf("card")
    override val imports = listOf("txt")
    override val importedName = "Text cards"
    override val loaded = true
    val sessions = mutableListOf<TestSession>()

    override suspend fun load() = Unit

    override fun starter() = TestCard("New")

    override fun canImport(text: String) = text.startsWith("card:")

    override fun imported(text: String) = importedStart(TestCard(text.substringAfter(':').trim()), emptyMap())

    override fun session(context: DocumentContext, start: CardStart<TestCard>) = TestSession(context, start, this).also { sessions += it }

    override suspend fun drawn(card: TestCard, name: String, files: FileStore) = listOf(printed(card))
}

/** What a test card prints: one see-through red pixel on Color. */
internal fun printed(card: TestCard) = Card(
    card.name,
    listOf(
        object : CardLayer {
            override val tag = CardLayer.COLOR
            override val widthPx = 1
            override val heightPx = 1

            override suspend fun pixels() = byteArrayOf(-1, 0, 0, 0x40)
        },
    ),
)

internal object TestParts : PartMap {
    override fun fieldOf(part: String) = part.substringBefore(':')

    override fun sectionOf(field: String) = "card"

    override fun focusesOnPick(field: String) = true
}

internal class TestSession(context: DocumentContext, start: CardStart<TestCard>, type: TestType) :
    CardSession<TestCard>(context, CardPrefs(null, "test"), PanelOrder(listOf("art"), listOf("card"))) {
    override val editor = CardDocument(start, TestStore(context.scope), TestFiles)
    override val actions = TestActions(this, type)
    override val fields = PartFields(editor, TestParts)

    @Composable
    override fun Screen(modifier: Modifier) = Unit
}

internal class TestActions(session: TestSession, type: TestType) :
    CardActions<TestCard>(session.editor, session.context, type, session.prefs) {
    private val editor = session.editor
    val received = mutableListOf<String>()

    override val pictureLayers = TestStack

    override fun exported() = object : ExportedCard {
        override suspend fun png() = editor.card.name.encodeToByteArray()

        override suspend fun layers() = error("Not used here")

        override suspend fun printed() = printed(editor.card)
    }

    override fun receiveText(text: String) = received.add(text)

    override fun suggestedName() = fileNameFor(editor.card.name)
}

/** A test card open in an editor in [program]. */
internal fun testSession(card: TestCard = TestCard("New"), program: TestProgram = TestProgram()): TestSession {
    val type = TestType()
    program.show(type.document(program, CardStart(card, FilePath.of("Untitled card.card"), untitled = true, saved = true)))
    return type.sessions.single()
}
