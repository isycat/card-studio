package com.isycat.cardstudio.modules.loader

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.isycat.cardstudio.cards.Card
import com.isycat.cardstudio.cards.CardFileType
import com.isycat.cardstudio.cards.CardLayer
import com.isycat.cardstudio.modules.CardPictures
import com.isycat.cardstudio.modules.CardPicturesCodec
import com.isycat.cardstudio.modules.CardProgramCodec
import com.isycat.cardstudio.modules.Link
import com.isycat.cardstudio.modules.ModuleFacts
import com.isycat.cardstudio.modules.ModuleService
import com.isycat.cardstudio.modules.ModuleServiceCodec
import com.isycat.cardstudio.modules.OpenedDocument
import com.isycat.cardstudio.modules.ProgramFacts
import com.isycat.cardstudio.modules.ProgramServiceCodec
import com.isycat.cardstudio.modules.SavedFilesCodec
import com.isycat.cardstudio.modules.TypeFacts
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.extension.EditorExtension
import com.isycat.editormodule.extension.EditorExtensionHost
import com.isycat.editormodule.extension.FileDocumentType
import com.isycat.editormodule.services.ServiceCodec
import kotlinx.coroutines.CompletableDeferred
import toolkit.files.FilePath
import toolkit.files.FileStore
import toolkit.files.Product
import toolkit.files.programDirectory

/**
 * An editor module loaded from a file of its own, as the program adds one it was built with: it opens the module's file
 * types ([cards] among them) in tabs. What else the module offers the program is a [service] of their own.
 */
class LoadedModule private constructor(internal val link: Link, private val module: ModuleService, facts: ModuleFacts) : EditorExtension {
    override val id = facts.id
    override val name = facts.name
    override val apiVersion = facts.apiVersion

    private val types = facts.types.map { if (it.cards) LoadedCards(this, it) else LoadedType(this, it) }

    /** The module's card files, for the program to print. */
    val cards: List<CardFileType> get() = types.filterIsInstance<CardFileType>()

    /** What the program draws behind the module's documents, which have no background of their own (but in a page). */
    var background: @Composable (Modifier) -> Modifier = { it }

    private val services = facts.services.toSet()

    /** Whether the module provides [codec]'s service. A call to one it does not provide fails. */
    fun offers(codec: ServiceCodec<*>): Boolean = codec.id in services

    /** The module's service of [codec], which it [offers]. */
    fun <S : Any> service(codec: ServiceCodec<S>): S = link.service(codec)

    /** Answers the module's calls to [codec]'s service with [service]. */
    fun <S : Any> provide(codec: ServiceCodec<S>, service: S) = link.provide(codec, service)

    override fun install(host: EditorExtensionHost) {
        for (type in types) host.files(type)
    }

    internal val pictures: CardPictures = link.service(CardPicturesCodec)

    private var answers: ProgramAnswers? = null

    /** The module's answers to [context]'s program, set up the first time. */
    private suspend fun met(context: DocumentContext): ProgramAnswers {
        answers?.let { if (it.context === context) return it }
        val new = ProgramAnswers(context, module, link.service(SavedFilesCodec))
        answers = new
        link.provide(ProgramServiceCodec, new)
        link.provide(CardProgramCodec, new.cards)
        module.meet(new.facts())
        return new
    }

    /** The document that [ask] has the module open; null where it opens none. */
    internal suspend fun document(context: DocumentContext, ask: suspend ModuleService.() -> OpenedDocument?): EditorDocument? {
        val answers = met(context)
        return module.ask()?.let(answers::opened)?.behind()
    }

    private fun LoadedDocument.behind() = also { it.background = { place -> this@LoadedModule.background(place) } }

    /** A new document of [type], which the program shows at once and the module makes meanwhile. */
    internal fun newDocument(type: TypeFacts, context: DocumentContext): EditorDocument {
        val made = CompletableDeferred<OpenedDocument>()
        val document = LoadedDocument.new(FilePath.of("Untitled.${type.extensions.first()}"), type.icon, made, module, context).behind()
        link.post({ made.completeExceptionally(it) }) {
            val answers = met(context)
            val opened = checkNotNull(module.new(type.id)) { "$name makes no new ${type.name}" }
            answers.add(opened, document)
            made.complete(opened)
        }
        return document
    }

    internal companion object {
        /** The module at the other end of [link], once it has told what it brings. It reads the interface's fonts from [fonts]. */
        suspend fun of(link: Link, fonts: FilePath? = programDirectory()): LoadedModule {
            val service = link.service(ModuleServiceCodec)
            val program = ProgramFacts(Product.id, Product.company, fonts?.text)
            return LoadedModule(link, service, service.start(program))
        }
    }
}

/** A file type of a loaded module. */
private open class LoadedType(protected val module: LoadedModule, private val facts: TypeFacts) : FileDocumentType {
    override val id get() = facts.id
    override val name get() = facts.name
    override val extensions get() = facts.extensions
    override val imports get() = facts.imports
    override val icon get() = facts.icon

    override fun new(context: DocumentContext): EditorDocument = module.newDocument(facts, context)

    override suspend fun open(context: DocumentContext, file: FilePath): EditorDocument? = module.document(context) { open(id, file.text) }

    override suspend fun recover(context: DocumentContext, copy: FilePath, file: FilePath?): EditorDocument? =
        module.document(context) { recover(id, copy.text, file?.text) }
}

private class LoadedCards(module: LoadedModule, facts: TypeFacts) :
    LoadedType(module, facts),
    CardFileType {
    /** The module reads the file itself: [files] are the program's, which it has too. */
    override suspend fun cards(files: FileStore, file: FilePath): List<Card> {
        val pictures = module.pictures
        val read = pictures.cards(id, file.text)
        return read.cards.mapIndexed { card, facts ->
            Card(
                facts.name,
                facts.layers.mapIndexed { layer, its ->
                    object : CardLayer {
                        override val tag get() = its.tag
                        override val widthPx get() = its.widthPx
                        override val heightPx get() = its.heightPx
                        override suspend fun pixels(): ByteArray = pictures.pixels(read.id, card, layer)
                    }
                },
            )
        }
    }
}
