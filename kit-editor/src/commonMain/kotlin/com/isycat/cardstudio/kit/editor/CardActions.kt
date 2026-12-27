package com.isycat.cardstudio.kit.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.isycat.cardstudio.cards.CardSheet
import com.isycat.cardstudio.cards.DocumentCommands
import com.isycat.cardstudio.cards.FileQuestions
import com.isycat.cardstudio.kit.platform.Received
import com.isycat.cardstudio.kit.platform.clipboardContents
import com.isycat.cardstudio.kit.platform.copyText
import com.isycat.cardstudio.kit.platform.filesStay
import com.isycat.cardstudio.kit.platform.ioDispatcher
import com.isycat.cardstudio.kit.platform.pasteArrivesByItself
import com.isycat.cardstudio.kit.ui.pictureFileName
import com.isycat.cardstudio.kit.ui.pictureIndex
import com.isycat.cardstudio.layered.LayeredDocuments
import com.isycat.compose.ditto.NoticeAction
import com.isycat.compose.ditto.Tone
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.extension.SaveOutcome
import com.isycat.editormodule.extension.saveToItsFile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import toolkit.files.FilePath
import toolkit.files.shown
import toolkit.ui.Notice

/**
 * What a card editor's menu items, buttons and shortcuts do with the open card ([editor]) in the program ([context]):
 * import, paste and drop, its pictures, the exports and the sheet. What was done is told in [said], and what went wrong
 * in the program's notice, rather than thrown. Slow work runs in the context's scope. A game adds what's its own (its
 * pictures, exports and parts) and says what its cards are ([type]).
 */
@Suppress("TooManyFunctions") // One entry point per menu item, button and shortcut.
abstract class CardActions<C : Any>(
    private val editor: CardDocument<C>,
    protected val context: DocumentContext,
    private val type: CardEditorType<C>,
    protected val prefs: CardPrefs,
) {
    /** The program's file dialogs; null where it has none, and what needs them isn't offered. */
    val questions: FileQuestions? = context.service(FileQuestions::class)

    /** The program's sheet, which cards are sent to; null where it has none. */
    val sheet: CardSheet? = context.service(CardSheet::class)

    /** The program's own open, save and close; null where only its menu has them. */
    val commands: DocumentCommands? = context.service(DocumentCommands::class)

    /** What the game's card files end in. */
    val extension: String get() = type.extensions.first()

    /** The tab this card is open in. */
    internal lateinit var tab: EditorDocument

    /** What was done last ("Exported kitchen finks.png"), for the status line. */
    var said by mutableStateOf("")
        private set

    /** Whether the program is asking for a picture: in a browser, one dropped on the page meanwhile is the answer. */
    internal var choosing by mutableStateOf(false)
        private set

    /** What's running in the background ("Exporting…"), so the buttons that would clash wait for it. */
    var busy by mutableStateOf<String?>(null)
        private set

    init {
        editor.pictures.onWebPictureFailed = { source, problem ->
            problem("Couldn't use the picture from ${source.substringAfter("://").substringBefore('/')}", problem)
        }
    }

    /** The card's picture stack, which the picture actions edit on the card [CardDocument.shown]. */
    protected abstract val pictureLayers: PictureLayers<C>

    /** The card the exports draw, fixed now. */
    protected abstract fun exported(): ExportedCard

    /** Takes pasted or dropped [text] that isn't a card to import; true when it was used. */
    protected open fun receiveText(text: String): Boolean = false

    /** Where the card frames are kept, for a game that reads them from a folder. */
    protected open val frames: FramesFolder? get() = null

    /** Draws cards with the frames in the [frames] folder, as it is now. */
    protected open fun readFrames() = Unit

    /** A file name for the card, from its name: its words, no symbols, no characters files can't have. */
    abstract fun suggestedName(): String

    /** Says [what] was done, in the status line. */
    fun say(what: String) {
        said = what
    }

    /** Tells the person what went wrong: [title], and why. */
    fun problem(title: String, why: String = "", actions: List<NoticeAction> = emptyList()) {
        context.tell(Notice(title, why, Tone.Warning, actions = actions), tab)
    }

    protected fun report(title: String, error: Throwable) = problem(title, error.message ?: error::class.simpleName.orEmpty())

    // New, open and import.

    /** Opens a new card in a tab of its own. */
    fun newCard() = context.show(type.new(context))

    /** Asks for a card another maker saved, and opens it as a new card. */
    fun importCard() {
        val questions = questions ?: return
        context.scope.launch {
            val file =
                questions.open(
                    "Import card",
                    type.importedName,
                    type.imports.map {
                        "*.$it"
                    },
                    prefs.folder(CardPrefs.IMPORTS),
                ).firstOrNull()
                    ?: return@launch
            prefs.setFolder(CardPrefs.IMPORTS, file.parent)
            context.open(file)
        }
    }

    private fun importText(text: String) {
        runCatching { type.imported(text) }
            .onSuccess { context.show(type.document(context, it)) }
            .onFailure { report("Couldn't import the card", it) }
    }

    // Card frames.

    /** Whether the card frames can come from a folder of the person's: on a computer, where the program has file dialogs. */
    val canChooseFrames: Boolean get() = questions != null && frames?.canChoose == true

    /**
     * Asks for the folder the card frames are kept in (one holding `assets`, `assets-hq` or both, as the plugin's own
     * folder does) and draws cards with its frames from then on.
     */
    fun chooseFrames() {
        val questions = questions ?: return
        val frames = frames ?: return
        context.scope.launch {
            val folder = questions.directory("Choose the frames directory", frames.chosen) ?: return@launch
            if (!frames.holdsFrames(folder, context.files)) {
                problem(
                    "No card frames in ${folder.name}",
                    "${folder.shown}\nThe frames directory holds the frames in a directory named ${FramesFolder.FRAMES}, " +
                        "and the upscaled ones in ${FramesFolder.HQ_FRAMES}. Choose the directory that has them.",
                )
                return@launch
            }
            frames.chosen = folder
            readFrames()
            say("Card frames now come from ${folder.shown}")
        }
    }

    // Pictures, paste and drop.

    /** Asks for one picture and gives its source (as the card stores it) to [use], leaving the card as it was when it can't be read. */
    fun choosePicture(title: String, use: (String) -> Unit) {
        context.scope.launch { pickPictures(title, several = false).firstOrNull()?.let { usePicked(it, use) } }
    }

    private suspend fun usePicked(file: FilePath, use: (String) -> Unit) {
        val source = runCatching { sourceFor(file) }.getOrElse { return report("Couldn't use ${file.name}", it) }
        // Read afresh, even where it's the source the card already named (the same file picked again).
        editor.pictures.reload(source)
        if (editor.pictures.pictureOf(source) == null) {
            problem("Couldn't use ${file.name}", "It isn't a picture that can be read: PNG, JPEG, WebP, GIF or BMP.")
        } else {
            use(source)
            say("Using ${file.name}")
        }
    }

    /** Asks for pictures, from the folder pictures last came from. */
    protected suspend fun pickPictures(title: String, several: Boolean): List<FilePath> {
        choosing = true
        val files = try {
            questions?.open(title, "Pictures", type.pictureKinds.map { "*.$it" }, prefs.folder(CardPrefs.PICTURES), several).orEmpty()
        } finally {
            choosing = false
        }
        files.firstOrNull()?.parent?.let { prefs.setFolder(CardPrefs.PICTURES, it) }
        return files
    }

    /**
     * [file] as a picture's source: its whole path, or where files don't stay ([filesStay]), the picture itself, kept in
     * memory until the card is saved.
     */
    protected suspend fun sourceFor(file: FilePath): String =
        if (filesStay) editor.pictures.paths.pathFor(file) else keep(file.name, context.files.read(file))

    private fun keep(name: String, bytes: ByteArray): String = editor.pictures.addPending(name, bytes, editor.pictures.sources(editor.card))

    /** Asks for pictures to add on top of the card's picture stack. */
    fun addPicture() {
        context.scope.launch {
            val files = pickPictures("Add artwork", several = true)
            runCatching { addPictures(files.map { sourceFor(it) }) }.onFailure { report("Couldn't add the pictures", it) }
        }
    }

    /** Adds the pictures at [sources] on top of the picture stack, and picks the last. */
    open fun addPictures(sources: List<String>) {
        if (sources.isEmpty()) return
        editor.edit(name = if (sources.size == 1) "Add picture" else "Add pictures") { pictureLayers.added(it, sources) }
        editor.pick("art:${pictureLayers.count(editor.shown) - 1}")
    }

    fun removePicture(index: Int) {
        editor.edit(name = "Remove picture") { pictureLayers.removed(it, index) }
        if (editor.picked == "art:$index") editor.picked = null
    }

    /** Moves picture [index] to [to] in the stack, bottom first, keeping it picked. */
    fun movePicture(index: Int, to: Int) {
        if (to == index) return
        editor.edit(name = "Reorder pictures") { pictureLayers.moved(it, index, to) }
        if (editor.picked == "art:$index") editor.picked = "art:$to"
    }

    /** Asks for a picture to use in place of picture [index] (its file moved, say), keeping its placement. */
    fun replacePicture(index: Int) {
        choosePicture("Replace picture") { source ->
            editor.edit(name = "Replace picture") { card ->
                if (index < pictureLayers.count(card)) pictureLayers.withSource(card, index, source) else card
            }
        }
    }

    /** Removes the picked picture, as Delete over the preview does. True if a picture was picked. */
    open fun deletePicked(): Boolean {
        val index = pictureIndex(editor.picked) ?: return false
        removePicture(index)
        return true
    }

    /**
     * Pastes what the clipboard holds: a card to import, card files, or a picture. False where the browser has yet to send
     * it ([pasteArrivesByItself]).
     */
    fun paste(): Boolean {
        if (pasteArrivesByItself) return false
        paste(runCatching(::clipboardContents).getOrNull() ?: Received())
        return true
    }

    /** Takes [received], what was pasted. */
    fun paste(received: Received) {
        context.scope.launch { if (!receive(received)) problem("Nothing to paste", "The clipboard has no card or picture.") }
    }

    /** Takes [received], what was dropped on the card. */
    fun drop(received: Received) {
        context.scope.launch { if (!receive(received)) problem("Couldn't use what was dropped", "Drop a card file or a picture.") }
    }

    /** Takes what a paste or drop brought: card files, each opened in a tab; pictures, added to this card; or text. */
    private suspend fun receive(received: Received): Boolean {
        val text = received.text
        val brought = received.pictures.filterKeys { type.isPicture(FilePath.of(it)) }
        return when {
            received.files.isNotEmpty() || brought.isNotEmpty() -> {
                val (pictures, others) = received.files.partition(type::isPicture)
                others.forEach(context::open)
                val sources = pictures.map { sourceFor(it) } + brought.map { (name, bytes) -> keep(name, bytes) }
                addPictures(sources)
                true
            }
            text == null -> false
            type.canImport(text) -> {
                importText(text)
                true
            }
            // A picture by its web address (pasted, or dragged from another page): the card names the address itself.
            isWebAddress(text) -> {
                addPictures(listOf(text.trim()))
                true
            }
            else -> receiveText(text)
        }
    }

    // A web address alone, rather than text for a field.
    private fun isWebAddress(text: String): Boolean = text.trim().let { editor.pictures.paths.isWeb(it) && it.none(Char::isWhitespace) }

    /**
     * Reads every picture the card takes from a file or the web again, as after they were changed elsewhere.
     * Pictures are only ever read again when asked: a file changing on its own never changes the card.
     */
    fun reloadPictures() = reload(editor.pictures.sources(editor.card).distinct())

    /** Reads the picture at [source] again. */
    fun reloadPicture(source: String) = reload(listOf(source))

    private fun reload(sources: List<String>) {
        val pictures = editor.pictures
        val reloading = sources.filter(pictures::canReload)
        if (reloading.isEmpty()) return say("No pictures to reload: a pasted picture has no file until the card is saved")
        reloading.forEach(pictures::reload)
        context.scope.launch {
            val missing = pictures.missing(reloading)
            if (missing.isEmpty()) {
                say(if (reloading.size == 1) "Reloaded ${pictureFileName(reloading[0])}" else "Reloaded ${reloading.size} pictures")
            } else {
                tellMissing(missing)
            }
        }
    }

    /** Says which of the card's pictures have no file any more, where any haven't. */
    internal suspend fun checkPictures() {
        val missing = editor.pictures.missing(editor.pictures.sources(editor.card))
        if (missing.isNotEmpty()) tellMissing(missing)
    }

    private fun tellMissing(missing: List<FilePath>) = problem(
        if (missing.size == 1) "Couldn't find a picture" else "Couldn't find ${missing.size} pictures",
        missing.joinToString("\n") { it.shown } + "\nReplace them from the picture's menu, or put the files back and reload.",
    )

    /** Shows [file] in the system's file manager; null where it can't be ([FileQuestions.canReveal]). */
    val reveal: ((FilePath) -> Unit)?
        get() = questions?.takeIf { it.canReveal }?.let { questions -> { file -> context.scope.launch { questions.reveal(file) } } }

    /** Copies [file]'s whole path, to paste elsewhere. */
    fun copyPath(file: FilePath) {
        runCatching { copyText(file.shown) }.onSuccess { say("Copied ${file.shown}") }.onFailure { report("Couldn't copy the path", it) }
    }

    // Exports and the sheet.

    /** Saves the card as a PNG at full print size, transparent where nothing is drawn. */
    fun exportPng() = export("PNG pictures", "png") { exported().png() }

    /** Saves the card as a layered picture, one layer per part: a Photoshop (`psd`) or Affinity Photo (`afphoto`) document. */
    fun exportLayered(kind: String) = export(if (kind == "psd") "Photoshop pictures" else "Affinity Photo pictures", kind) { file ->
        val picture = exported().layers()
        withContext(ioDispatcher) {
            LayeredDocuments.make(file.name, picture.width, picture.height, picture.parts, file.parent?.shown.orEmpty())
        }
    }

    /** Saves the card as a `.cscard` file, which holds its printed layers. */
    fun exportCardFile() = export("Printed cards", CSCARD) {
        val card = exported().printed()
        withContext(ioDispatcher) {
            SheetCardFile.encode(card, editor.file.shown.takeUnless { editor.untitled || !filesStay })
        }.encodeToByteArray()
    }

    /**
     * Saves a copy of the card as the game's own card file, with its pictures inside it so it opens anywhere. The card
     * stays open as it was, its own file unchanged.
     */
    fun exportCard() = export(type.name, type.extensions.first()) {
        editor.files.encode(editor.pictures.withPicturesInside(editor.card)).encodeToByteArray()
    }

    /** Asks where to save the card as [kind] ("PNG pictures"), then has [make] make the file. */
    // Drawing can fail as reading a picture or allocating memory can, and writing as a disk can.
    @Suppress("TooGenericExceptionCaught")
    private fun export(kind: String, extension: String, make: suspend (FilePath) -> ByteArray) {
        val questions = questions ?: return
        if (busy != null) return
        context.scope.launch {
            val folder = prefs.folder(CardPrefs.EXPORTS) ?: editor.folder
            val name = "${suggestedName()}.$extension"
            try {
                val file = questions.save("Export .$extension", kind, folder?.resolve(name) ?: FilePath.of(name)) { file ->
                    busy = "Exporting…"
                    editor.pictures.load(editor.card)
                    val bytes = make(file)
                    context.files.write(file, bytes)
                } ?: return@launch
                prefs.setFolder(CardPrefs.EXPORTS, file.parent)
                say("Exported ${file.name}")
            } catch (e: Exception) {
                report("Couldn't export the card", e)
            } finally {
                busy = null
            }
        }
    }

    /** Saves the card, asking where when it has no file yet, and adds its file to the end of the sheet. */
    @Suppress("TooGenericExceptionCaught") // Reading and drawing the card can fail in the program's own ways.
    fun sendToSheet() {
        val sheet = sheet ?: return
        if (busy != null) return
        context.scope.launch {
            busy = "Sending…"
            try {
                if (saved()) {
                    sheet.add(editor.file)
                    say("Sent ${suggestedName()} to the sheet")
                }
            } catch (e: Exception) {
                report("Couldn't send the card to the sheet", e)
            } finally {
                busy = null
            }
        }
    }

    // Saves the card where it isn't as its file has it. False when the person doesn't say where, or it can't be written.
    private suspend fun saved(): Boolean {
        if (editor.untitled) {
            val snapshot = editor.snapshot()
            val file = questions?.save("Save card as", type.name, editor.file.sibling("${suggestedName()}.${type.extensions.first()}")) {
                snapshot.write(context.files, it)
            } ?: return false
            snapshot.savedAs(file)
            return true
        }
        val outcome = if (editor.dirty) tab.saveToItsFile(context.files) else SaveOutcome.Saved
        if (outcome is SaveOutcome.NotSaved) problem("Couldn't save the card", outcome.why)
        return outcome == SaveOutcome.Saved
    }

    companion object {
        const val CSCARD = "cscard"

        /** A file name from a card's [name]: its words, no characters files can't have; "card" when there are none. */
        fun fileNameFor(name: String): String =
            name.trim().replace(Regex("""[\\/:*?"<>|]+"""), "").replace(Regex("\\s+"), " ").ifBlank { "card" }
    }
}
