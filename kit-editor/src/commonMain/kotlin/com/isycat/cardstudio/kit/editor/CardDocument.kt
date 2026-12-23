package com.isycat.cardstudio.kit.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.isycat.cardstudio.kit.card.CardFiles
import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.cardstudio.kit.io.absoluteFile
import com.isycat.cardstudio.kit.io.nameWithoutExtension
import com.isycat.cardstudio.kit.io.parentFile
import com.isycat.cardstudio.kit.ui.PreviewEditing
import com.isycat.cardstudio.kit.ui.ShownLayers

/**
 * One of the cards open in a [CardDocument], with what's its own: its [file], whether it's saved, whether it's [fresh],
 * and its undo history. [id] tells it from the others for as long as it's open.
 */
class OpenCard<C : Any> internal constructor(val id: String) {
    /** The card, or null before one is started or opened in its place. */
    var card by mutableStateOf<C?>(null)
        internal set

    /** The card's file, once it's been opened from or saved to one. */
    var file by mutableStateOf<LocalFile?>(null)
        internal set

    /** The card as last saved or opened; anything else is unsaved work. */
    internal var saved by mutableStateOf<C?>(null)

    val dirty: Boolean get() = card != null && card != saved

    /** See [CardDocument.fresh]. */
    var fresh by mutableStateOf(false)

    /** The card's name for titles and lists: its file's name, or "Untitled card" before it has one. */
    val title: String get() = file?.nameWithoutExtension ?: CardDocument.UNTITLED

    internal val history = History<C>()

    /** Whether a card opened now can take this one's place, as nothing would be lost: none yet, or a fresh one. */
    internal val untouched: Boolean get() = card == null || fresh
}

/**
 * The cards open in the editor, each a document of its own ([cards]), and the one being edited, in [front]: everything
 * about it that isn't the card itself, its file, whether it's saved, undo and redo, which part is picked, and the
 * pictures the cards use ([pictures]). The members that don't name a card act on the one in front. Starting a card
 * always opens it beside the others; opening one takes the place of an untouched one in front. Edits go through [edit] so
 * they can be undone;
 * typing in one field within a moment is one undo step. Cards are read and written with the game's [files].
 */
@Suppress("TooManyFunctions") // One holder for the open cards' state and what's done to them, as the editor's menus offer it.
open class CardDocument<C : Any>(val prefs: PluginPrefs, val pictures: PictureStore<C>, val files: CardFiles<C>) {
    private var opened = 0

    private fun another() = OpenCard<C>("card-${++opened}")

    /** The cards open, in the order they were opened. There's always one, though it may have no card yet. */
    var cards by mutableStateOf(listOf(another()))
        private set

    /** The card being edited, one of [cards]. */
    var front by mutableStateOf(cards.single())
        private set

    /** The card in front, or null before one is started or opened. */
    val card: C? get() = front.card

    /**
     * The card the panels and the preview show, which [edit] changes unless asked to change the whole card: [card] by
     * default. A game whose cards have faces gives the face shown.
     */
    open val shown: C? get() = card

    /** The card in front's file, once it's been opened from or saved to one. */
    val file: LocalFile? get() = front.file

    /** Whether the card in front has unsaved work. */
    val dirty: Boolean get() = front.dirty

    /** Whether any card open has unsaved work. */
    val anyDirty: Boolean get() = cards.any { it.dirty }

    /**
     * True while the card in front is the blank one the editor starts with and nothing has been done to it yet: the
     * preview offers to open a card over it until it's edited, opened over or started on.
     */
    var fresh: Boolean
        get() = front.fresh
        set(value) {
            front.fresh = value
        }

    /** The card in front's name for titles and lists: its file's name, or "Untitled card" before it has one. */
    val title: String get() = front.title

    /**
     * The part picked in the preview, or whose field has focus, as the scene names it: an element's id (`name`), or
     * `art:N` for one of several. The preview outlines it.
     */
    var picked by mutableStateOf<String?>(null)

    /**
     * The field being edited on the card itself, where the game's preview offers that: clicking the name on the card
     * types the name there. It goes away with the card it belongs to.
     */
    val onCard = PreviewEditing()

    /**
     * What the preview shows (the card, its print layers), picked from its layer menu. Kept here rather than in the
     * preview, so a change of layout (a narrow window) that builds the preview again doesn't reset it.
     */
    var shownLayers by mutableStateOf(ShownLayers())

    /**
     * A request for the panels to bring a part's field into view and focus it, made when the part is clicked in the
     * preview. [FocusRequest.serial] changes with every request, so asking for the same field twice still moves to it.
     */
    var focusRequest by mutableStateOf<FocusRequest?>(null)
        private set

    val canUndo: Boolean get() = front.history.canUndo
    val undoDepth: Int get() = front.history.undoDepth

    /** The name of the step undo would take back for the card in front, as Undo shows it; null with nothing to undo. */
    val undoName: String? get() = front.history.undoName
    val canRedo: Boolean get() = front.history.canRedo

    /**
     * Starts [card] as new, unsaved work, in front: always beside the other cards, even a [fresh] one, as asking for a new
     * card asks for one more. Only while there's no card (none yet, or the last one closed) does it take that empty
     * place. A [blank] card is the one the editor starts with: it's [fresh], with nothing to save until it's edited.
     */
    fun newCard(card: C, blank: Boolean = false) {
        place(card, null, saved = card.takeIf { blank }, reuse = front.card == null)
        fresh = blank
    }

    /**
     * Opens the card in [file] in front, beside the others or in place of the one in front while that's untouched (none
     * yet, or [fresh]), or brings it to the front when it's open already. Fails with the reason when it can't be read.
     */
    fun open(file: LocalFile): Result<Unit> = runCatching {
        val whole = file.absoluteFile
        val dir = whole.parentFile
        cards.firstOrNull { it.file == whole }?.let { return@runCatching show(it.id) }
        val card = files.read(file).let { if (dir != null) files.withWholePaths(it, dir) else it }
        place(card, whole, saved = card, reuse = front.untouched)
        prefs.rememberCard(file)
        prefs.cardDir = dir
    }

    /**
     * Opens an imported card as new, unsaved work, as [open] places a card, with any pictures it carried waiting to be
     * saved beside it.
     */
    fun openImported(card: C, images: Map<String, ByteArray>) {
        pictures.adopt(images)
        place(card, null, saved = null, reuse = front.untouched)
    }

    /** Brings the card [id], one of [cards], to the front. */
    fun show(id: String) {
        val open = cards.first { it.id == id }
        if (open === front) return
        front = open
        broughtToFront()
    }

    /**
     * Closes the card [id] without asking (the caller asks about unsaved work first). The card after it comes to the
     * front if it was there, or the one before when it was last; closing the only one leaves none in its place.
     */
    fun close(id: String) {
        val open = cards.firstOrNull { it.id == id } ?: return
        val at = cards.indexOf(open)
        val rest = cards - open
        cards = rest.ifEmpty { listOf(another()) }
        if (open === front) {
            front = cards[at.coerceAtMost(cards.lastIndex)]
            broughtToFront()
        }
    }

    /**
     * Saves the card in front to [target] (or its own file): pictures that only exist in memory (pasted or imported)
     * are written beside it first, in `<card>-art`, and the card then refers to them by path.
     */
    fun save(target: LocalFile? = file): Result<LocalFile> = save(front, target)

    /** Saves [open], one of [cards], to [target] (or its own file), as [save] saves the card in front. */
    fun save(open: OpenCard<C>, target: LocalFile? = open.file): Result<LocalFile> = runCatching {
        val card = checkNotNull(open.card) { "There's no card to save" }
        val destination = checkNotNull(target) { "Choose where to save the card" }.absoluteFile
        val withFiles = pictures.writePending(card, destination)
        files.write(withFiles, destination)
        if (withFiles != card) {
            // Undoing past the save must not bring back sources that only existed in memory.
            val renames = pictures.sources(card).zip(pictures.sources(withFiles)).filter { (old, new) -> old != new }.toMap()
            open.history.rewrite { pictures.rename(it, renames) }
        }
        open.card = withFiles
        open.saved = withFiles
        open.file = destination
        if (open === front) pictures.cardDir = destination.parentFile
        prefs.rememberCard(destination)
        prefs.cardDir = destination.parentFile
        destination
    }

    /**
     * Writes a copy of the card to [target], its pictures kept inside it ([PictureStore.withPicturesInside]), to share:
     * the card's own file, and what's saved, stay as they are.
     */
    fun exportCopy(target: LocalFile): Result<LocalFile> = runCatching {
        val card = checkNotNull(card) { "There's no card to export" }
        files.write(pictures.withPicturesInside(card), target)
        target
    }

    /**
     * Applies [change] to the card as one undoable edit; [key] merges quick edits to the same field into one step. A
     * game that edits a card a part at a time ([applied]) changes the part being edited, or the [whole] card. Undo and
     * Redo show the step as [name], or else as [stepName] makes it of [key].
     */
    fun edit(key: Any? = null, whole: Boolean = false, name: String? = null, change: (C) -> C) {
        val open = front
        val before = open.card ?: return
        val (after, step) = applied(before, change, whole, key)
        if (after == before) return
        open.history.record(before, step, name ?: stepName(key))
        open.card = after
        open.fresh = false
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
        val history = front.history
        history.beginStep(name)
        try {
            block()
        } finally {
            history.endStep()
        }
    }

    fun undo() {
        val open = front
        val current = open.card ?: return
        open.history.undo(current)?.let { open.card = it }
    }

    fun redo() {
        val open = front
        val current = open.card ?: return
        open.history.redo(current)?.let { open.card = it }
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

    /** The folder pictures and relative paths are read from: the card in front's file's. */
    val folder: LocalFile? get() = file?.parentFile

    /**
     * Called when another card comes to the front (started, opened, or picked from the open ones), for a game to forget
     * what it kept about the last one.
     */
    protected open fun replaced() = Unit

    // Puts card in front: in place of the card there when reuse, otherwise as a card of its own after the others.
    private fun place(card: C, file: LocalFile?, saved: C?, reuse: Boolean) {
        val open = front.takeIf { reuse } ?: another().also { cards = cards + it }
        open.card = card
        open.file = file
        open.saved = saved
        open.fresh = false
        open.history.clear()
        front = open
        broughtToFront()
    }

    // What belongs to the card that was in front goes with it: what was picked or being typed on it.
    private fun broughtToFront() {
        replaced()
        picked = null
        onCard.close()
        focusRequest = null
        pictures.cardDir = front.file?.parentFile
    }

    companion object {
        const val UNTITLED = "Untitled card"
    }
}

/** Bring the field [field] into view, and focus it unless [focus] is false; see [CardDocument.focusRequest]. */
data class FocusRequest(val field: String, val serial: Int, val focus: Boolean = true)
