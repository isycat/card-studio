package com.isycat.cardstudio.kit.editor

import com.isycat.cardstudio.cards.Card
import com.isycat.cardstudio.cards.CardFileType
import com.isycat.cardstudio.kit.card.CardFiles
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.EditorDocument
import toolkit.files.FilePath
import toolkit.files.FileStore

/**
 * One game's card files as the program opens and prints them: read with the game's [codec], each edited in a tab of its
 * own ([session]), and drawn for printing without one ([drawn]). What a game draws with, its fonts and designs, is
 * [load]ed before any card is drawn.
 */
abstract class CardEditorType<C : Any> : CardFileType {
    protected abstract val codec: CardFiles<C>

    /** What the files of other card makers it [imports] are called in dialogs. */
    abstract val importedName: String

    /** The kinds of picture a card can use, by extension. */
    open val pictureKinds: List<String> get() = PICTURES

    /** Whether what the game draws with is here, so [load] has nothing to do. */
    abstract val loaded: Boolean

    /** Fetches and reads what the game draws with, where it isn't here. Fails, with why, when it can't be fetched. */
    abstract suspend fun load()

    /** A new card, as New starts it. Asked before [load] too. */
    abstract fun starter(): C

    /** Whether [text] (pasted, dropped or read from a file) is a card [imported] can read. */
    open fun canImport(text: String): Boolean = false

    /** The card in [text], another maker's, as new, unsaved work. Fails with the reason when it can't be read. */
    open fun imported(text: String): CardStart<C> = throw IllegalArgumentException("It isn't a card")

    /** The editor of the card [start] holds. */
    protected abstract fun session(context: DocumentContext, start: CardStart<C>): CardSession<C>

    /**
     * [card] (its file's name is [name]), drawn as the export draws it: one a face, in order, its pictures read from
     * [files] and its whole paths. What the editor shows and what's printed come from the same drawing.
     */
    protected abstract suspend fun drawn(card: C, name: String, files: FileStore): List<Card>

    /** Where a new card would be saved. */
    protected val untitled: FilePath get() = FilePath.of("${CardDocument.UNTITLED}.${extensions.first()}")

    /** [card] as another maker's text gave it, with the [pictures] it carried. */
    protected fun importedStart(card: C, pictures: Map<String, ByteArray>): CardStart<C> =
        CardStart(card, untitled, untitled = true, pictures = pictures)

    /** The document that starts as [start]. */
    fun document(context: DocumentContext, start: CardStart<C>): EditorDocument = CardTab(this, session(context, start))

    final override fun new(context: DocumentContext): EditorDocument =
        document(context, CardStart(starter(), untitled, untitled = true, saved = true))

    final override suspend fun open(context: DocumentContext, file: FilePath): EditorDocument? {
        val text = context.files.read(file).decodeToString()
        if (extensions.none { it.equals(file.extension, ignoreCase = true) }) {
            if (!canImport(text)) return null
            // An importer can read the plugin's own files, like the sets' sizes.
            load()
            return document(context, imported(text))
        }
        return document(context, CardStart(card(text, file), file, untitled = false))
    }

    final override suspend fun recover(context: DocumentContext, copy: FilePath, file: FilePath?): EditorDocument {
        val card = card(context.files.read(copy).decodeToString(), file ?: copy)
        return document(context, CardStart(card, file ?: untitled, untitled = file == null, saved = false))
    }

    final override suspend fun cards(files: FileStore, file: FilePath): List<Card> {
        val card = card(files.read(file).decodeToString(), file)
        load()
        return drawn(card, file.nameWithoutExtension, files)
    }

    // The card in [text], its pictures' relative paths read from [file]'s folder.
    private fun card(text: String, file: FilePath): C {
        val card = runCatching { codec.decode(text) }
            .getOrElse { throw IllegalArgumentException(it.message ?: "${file.name} isn't a card", it) }
        return file.parent?.let { codec.withWholePaths(card, it) } ?: card
    }

    companion object {
        val PICTURES = listOf("png", "jpg", "jpeg", "jfif", "jpe", "webp", "bmp", "gif")
    }

    /** Whether [file] is a picture a card can use. */
    fun isPicture(file: FilePath): Boolean = pictureKinds.any { it.equals(file.extension, ignoreCase = true) }
}
