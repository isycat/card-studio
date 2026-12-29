package com.isycat.cardstudio.modules.entry

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import com.isycat.cardstudio.cards.Card
import com.isycat.cardstudio.cards.CardFileType
import com.isycat.cardstudio.modules.CardFacts
import com.isycat.cardstudio.modules.CardPictures
import com.isycat.cardstudio.modules.CardPicturesCodec
import com.isycat.cardstudio.modules.CardProgramCodec
import com.isycat.cardstudio.modules.CardsFacts
import com.isycat.cardstudio.modules.ContextFacts
import com.isycat.cardstudio.modules.LayerFacts
import com.isycat.cardstudio.modules.Link
import com.isycat.cardstudio.modules.ModuleFacts
import com.isycat.cardstudio.modules.ModuleService
import com.isycat.cardstudio.modules.ModuleServiceCodec
import com.isycat.cardstudio.modules.OpenedDocument
import com.isycat.cardstudio.modules.ProgramFacts
import com.isycat.cardstudio.modules.ProgramService
import com.isycat.cardstudio.modules.ProgramServiceCodec
import com.isycat.cardstudio.modules.SavedFilesCodec
import com.isycat.cardstudio.modules.Still
import com.isycat.cardstudio.modules.TypeFacts
import com.isycat.cardstudio.modules.ViewInput
import com.isycat.cardstudio.modules.ViewPicture
import com.isycat.cardstudio.modules.ViewPlace
import com.isycat.cardstudio.modules.ViewSize
import com.isycat.editormodule.Command
import com.isycat.editormodule.extension.DocumentSnapshot
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.extension.EditorExtension
import com.isycat.editormodule.extension.FileDocumentType
import com.isycat.editormodule.extension.SaveOutcome
import com.isycat.editormodule.host.systemHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import toolkit.files.FilePath
import toolkit.files.Product

/**
 * Answers a program's calls to [extension] over [link], on the interface's thread, which [scope] runs on. [extra] offers
 * more services. A module in a file of its own is opened by its platform's entry (openModule), which does this.
 */
fun serve(link: Link, scope: CoroutineScope, extension: EditorExtension, extra: (Link) -> Unit = {}) {
    val module = ServedModule(link, scope, extension)
    link.provide(ModuleServiceCodec, module)
    link.provide(CardPicturesCodec, module.cards)
    extra(link)
}

@Suppress("TooManyFunctions") // One for each call.
private class ServedModule(private val link: Link, private val scope: CoroutineScope, private val extension: EditorExtension) :
    ModuleService {
    private val types = LinkedHashMap<String, FileDocumentType>()
    private val taken = HashMap<Long, DocumentSnapshot>()
    private val program = link.service(ProgramServiceCodec)
    private var context: ProgramContext? = null
    private var next = 0L

    /** The program's fonts that could not be read, until there is a log to tell. */
    private val missing = ArrayList<Pair<String, Exception>>()

    val cards = ServedCards()

    private val documents get() = checkNotNull(context) { "the program did not say what it has" }

    private fun document(id: Long): ServedDocument = documents.byId(id)

    private fun type(id: String): FileDocumentType = requireNotNull(types[id]) { "$id is none of its file types" }

    override suspend fun start(program: ProgramFacts): ModuleFacts {
        Product.start(program.product, program.company)
        program.directory?.let { readFonts(FilePath.of(it)) { file, problem -> missing += file to problem } }
        tellSnapshotChanges(scope)
        useClipboard(this.program)
        extension.install(InstalledTypes(extension.id, types))
        return ModuleFacts(
            extension.id,
            extension.name,
            extension.apiVersion,
            types.values.map { TypeFacts(it.id, it.name, it.extensions, it.imports, it.icon, it is CardFileType) },
            link.services,
        )
    }

    override suspend fun meet(context: ContextFacts) {
        val saves = ProgramFiles(context.services, link.service(CardProgramCodec))
        link.provide(SavedFilesCodec, saves)
        val met = ProgramContext(context.preferences?.let(::preferencesAt), program, saves, scope, extension.name)
        this.context = met
        for ((file, problem) in missing) met.log.warning("The program's font $file could not be read", problem.stackTraceToString())
        missing.clear()
    }

    override suspend fun new(type: String): OpenedDocument? = type(type).new(documents)?.let { documents.served(it).opened() }

    override suspend fun open(type: String, file: String): OpenedDocument? = opened { type(type).open(documents, FilePath.of(file)) }

    override suspend fun recover(type: String, copy: String, file: String?): OpenedDocument? =
        opened { type(type).recover(documents, FilePath.of(copy), file?.let(FilePath::of)) }

    private suspend fun opened(read: suspend () -> EditorDocument?): OpenedDocument? =
        withContext(Dispatchers.Default) { read() }?.let { documents.served(it).opened() }

    override suspend fun picture(document: Long, size: ViewSize, after: Long): ViewPicture = document(document).picture(size, after)

    override suspend fun input(document: Long, events: List<ViewInput>) = document(document).input(events)

    override suspend fun focused(document: Long, focused: Boolean) = document(document).focused(focused)

    override suspend fun view(document: Long, parent: Long, place: ViewPlace): Long = document(document).view(parent, place)

    override suspend fun shown(document: Long, shown: Boolean) {
        document(document).shown = shown
    }

    override suspend fun still(document: Long): Still? = document(document).still()

    override suspend fun focus(document: Long) = document(document).focus()

    override suspend fun undo(document: Long) {
        document(document).document.undo?.undo()
    }

    override suspend fun redo(document: Long) {
        document(document).document.undo?.redo()
    }

    override suspend fun jump(document: Long, depth: Int) {
        document(document).document.undo?.jumpTo(depth)
    }

    override suspend fun perform(document: Long, command: String) {
        val known = Command.STANDARD.firstOrNull { it.id == command } ?: return
        document(document).document.perform(known)
    }

    override suspend fun choose(document: Long, path: List<Int>) = document(document).choose(path)

    override suspend fun dropped(document: Long, files: List<String>) {
        document(document).document.dropped(files.map(FilePath::of))
    }

    override suspend fun take(document: Long, copy: Boolean): Long {
        val its = document(document).document
        val snapshot = checkNotNull(if (copy) its.crashCopy() else its.snapshot()) { "${its.title} saves itself" }
        return (++next).also { taken[it] = snapshot }
    }

    private fun taken(id: Long): DocumentSnapshot = checkNotNull(taken[id]) { "the content $id is no longer kept" }

    override suspend fun write(taken: Long, file: String): String? {
        val content = taken(taken)
        withContext(Dispatchers.Default) { content.write(systemHost.files, FilePath.of(file)) }
        return content.said
    }

    override suspend fun savedAs(taken: Long, file: String) {
        taken(taken).savedAs(FilePath.of(file))
        // The program takes it for saved already: it hears how it is, though that be no change here.
        documents.tellAll()
    }

    override suspend fun drop(taken: Long) {
        this.taken -= taken
    }

    override suspend fun save(document: Long, file: String?): String? {
        val its = document(document).document
        val outcome = if (file == null) its.saveAndWait() else its.saveAndWait(FilePath.of(file))
        return (outcome as? SaveOutcome.NotSaved)?.why
    }

    override suspend fun discard(document: Long) = document(document).document.discard()

    override suspend fun close(document: Long) = documents.closed(document)

    override suspend fun noticeAction(notice: Long, action: Int) = documents.noticeAction(notice, action)

    override suspend fun interfaceSize(size: Float) {
        interfaceSize = size
    }

    /** The module's card files as pictures. */
    inner class ServedCards : CardPictures {
        private inner class Read(val type: String, val file: String) {
            var cards: List<Card>? = null
        }

        private val turn = Mutex()
        private val read = LinkedHashMap<Long, Read>()

        override suspend fun cards(type: String, file: String): CardsFacts = turn.withLock {
            val its = Read(type, file)
            val cards = its.read()
            val id = ++next
            read[id] = its
            // The oldest are read again where they are asked for.
            read.values.toList().dropLast(CARDS_KEPT).forEach { it.cards = null }
            CardsFacts(id, cards.map { card -> CardFacts(card.name, card.layers.map { LayerFacts(it.tag, it.widthPx, it.heightPx) }) })
        }

        private suspend fun Read.read(): List<Card> = cards ?: withContext(Dispatchers.Default) {
            val type = requireNotNull(type(type) as? CardFileType) { "${type(type).name} are no cards" }
            type.cards(systemHost.files, FilePath.of(file))
        }.also { cards = it }

        override suspend fun pixels(cards: Long, card: Int, layer: Int): ByteArray = turn.withLock {
            val read = requireNotNull(read[cards]) { "the cards $cards were not read" }.read()
            withContext(Dispatchers.Default) { read[card].layers[layer].pixels() }
        }
    }

    private companion object {
        const val CARDS_KEPT = 16
    }
}

/** The size the person gave the program's interface. */
internal var interfaceSize by mutableFloatStateOf(1f)

/** Has the module copy and paste through [program], which has the window that owns the clipboard. */
internal expect fun useClipboard(program: ProgramService)
