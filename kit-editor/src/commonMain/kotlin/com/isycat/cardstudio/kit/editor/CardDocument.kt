package com.isycat.cardstudio.kit.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.isycat.cardstudio.kit.card.CardFiles
import com.isycat.cardstudio.kit.ui.PreviewEditing
import com.isycat.cardstudio.kit.ui.ShownLayers
import com.isycat.editormodule.extension.DocumentSnapshot
import toolkit.files.FilePath
import toolkit.files.FileStore

/**
 * What a card document opens with: the [card], its [file] (for one never saved, where Save would put it), whether it's
 * [untitled], and whether there's nothing to save until it's edited ([saved]), as when it's as its file has it. [pictures] came with an
 * imported card, by the names its sources use.
 */
class CardStart<C : Any>(
    val card: C,
    val file: FilePath,
    val untitled: Boolean,
    val saved: Boolean = !untitled,
    val pictures: Map<String, ByteArray> = emptyMap(),
)

/**
 * The card open in one tab: everything about it that isn't the card itself, its file, whether it's saved, undo and redo,
 * which part is picked, and the pictures it uses ([pictures]). Edits go through [edit] so they can be undone; typing in
 * one field within a moment is one undo step. The card is read and written with the game's [files].
 */
@Suppress("TooManyFunctions") // One holder for the open card's state and what's done to it, as the editor's menus offer it.
open class CardDocument<C : Any>(start: CardStart<C>, val pictures: PictureStore<C>, val files: CardFiles<C>) {
    /** Undo and redo, which also hold the card. */
    val history = History(start.card, start.card.takeIf { start.saved })

    /** The card. */
    val card: C get() = history.state

    /**
     * The card the panels and the preview show, which [edit] changes unless asked to change the whole card: [card] by
     * default. A game whose cards have faces gives the face shown.
     */
    open val shown: C get() = card

    /** The card's file; for one never saved ([untitled]), where Save would put it. */
    var file by mutableStateOf(start.file)
        private set

    var untitled by mutableStateOf(start.untitled)
        private set

    /** Whether the card has unsaved work. */
    val dirty: Boolean get() = card != history.saved

    /** The card's name for titles: its file's name, or "Untitled card" before it has one. */
    val title: String get() = if (untitled) UNTITLED else file.nameWithoutExtension

    /** The folder pictures and relative paths are read from: the card's file's. */
    val folder: FilePath? get() = if (untitled) null else file.parent

    init {
        pictures.cardDir = folder
        if (start.pictures.isNotEmpty()) pictures.adopt(start.pictures)
    }

    /**
     * The part picked in the preview, or whose field has focus, as the scene names it: an element's id (`name`), or
     * `art:N` for one of several. The preview outlines it.
     */
    var picked by mutableStateOf<String?>(null)

    /**
     * The field being edited on the card itself, where the game's preview offers that: clicking the name on the card
     * types the name there.
     */
    val onCard = PreviewEditing()

    /** What the preview shows (the card, its print layers), picked from its layer menu. */
    var shownLayers by mutableStateOf(ShownLayers())

    /**
     * A request for the panels to bring a part's field into view and focus it, made when the part is clicked in the
     * preview. [FocusRequest.serial] changes with every request, so asking for the same field twice still moves to it.
     */
    var focusRequest by mutableStateOf<FocusRequest?>(null)
        private set

    /**
     * The card as it stands, to write to any file. Pictures that only exist in memory (pasted or imported) are written
     * beside it first, in `<card>-art`, and the card then refers to them by path; where files don't stay (the browser),
     * they're kept in the card itself.
     */
    fun snapshot(): DocumentSnapshot = Snapshot(card)

    private inner class Snapshot(private val taken: C) : DocumentSnapshot {
        private var written = taken

        override suspend fun write(files: FileStore, file: FilePath) {
            written = pictures.writePending(taken, file, files)
            files.write(file, this@CardDocument.files.encode(written).encodeToByteArray())
        }

        override fun savedAs(file: FilePath) {
            val renames = pictures.sources(taken).zip(pictures.sources(written)).filter { (old, new) -> old != new }.toMap()
            // Undoing past the save must not bring back sources that only existed in memory.
            history.saved(written) { if (renames.isEmpty()) it else pictures.rename(it, renames) }
            this@CardDocument.file = file
            untitled = false
            pictures.cardDir = file.parent
        }
    }

    /** The card as it stands with its pasted pictures inside it, for the copy kept against a crash. */
    fun crashCopy(): DocumentSnapshot = object : DocumentSnapshot {
        private val text = files.encode(pictures.withPendingInside(card))

        override suspend fun write(files: FileStore, file: FilePath) = files.write(file, text.encodeToByteArray())

        override fun savedAs(file: FilePath) = Unit
    }

    /**
     * Applies [change] to the card as one undoable edit; [key] merges quick edits to the same field into one step. A
     * game that edits a card a part at a time ([applied]) changes the part being edited, or the [whole] card. Undo and
     * Redo show the step as [name], or else as [stepName] makes it of [key].
     */
    fun edit(key: Any? = null, whole: Boolean = false, name: String? = null, change: (C) -> C) {
        val (after, step) = applied(card, change, whole, key)
        if (after != card) history.record(after, step, name ?: stepName(key))
    }

    /**
     * [card] with [change] applied, and the key the edit is recorded under: the whole card and [key] unless a game edits
     * a card a part at a time (one face of a double-faced card), when it's the part being edited unless [whole].
     */
    protected open fun applied(card: C, change: (C) -> C, whole: Boolean, key: Any?): Pair<C, Any?> = change(card) to key

    /**
     * The name Undo and Redo show for an edit recorded under [key] that gives no name of its own. A game names its own
     * fields' keys ("hp" is "Change HP") and leaves the rest to this; with no key it is "Edit card".
     */
    open fun stepName(key: Any?): String = StepNames.of(key)

    /** Groups the edits [block] makes into one undo step, named [name] (or by its first edit when null). */
    fun step(name: String? = null, block: () -> Unit) {
        history.beginStep(name)
        try {
            block()
        } finally {
            history.endStep()
        }
    }

    /**
     * Picks [part] (as the preview does when it's clicked) and asks the panels to bring [field] into view: the part's
     * own, or one of its fields. [focus] false only scrolls to it, for a part being edited on the card itself, where
     * the typing belongs to the card and not to the panel.
     */
    fun pick(part: String?, field: String? = part, focus: Boolean = true) {
        picked = part
        if (field != null) focusRequest = FocusRequest(field, (focusRequest?.serial ?: 0) + 1, focus)
    }

    /** Marks [focusRequest] done, so a field shown later doesn't take focus for an old pick. */
    fun focusHandled() {
        focusRequest = null
    }

    companion object {
        const val UNTITLED = "Untitled card"
    }
}

/** Bring the field [field] into view, and focus it unless [focus] is false; see [CardDocument.focusRequest]. */
data class FocusRequest(val field: String, val serial: Int, val focus: Boolean = true)
