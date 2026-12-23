package com.isycat.cardstudio.kit.editor

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.SaveAs
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.isycat.cardstudio.generator.GeneratorCard
import com.isycat.cardstudio.generator.GeneratorDocument
import com.isycat.cardstudio.generator.GeneratorHistory
import com.isycat.cardstudio.generator.GeneratorHost
import com.isycat.cardstudio.generator.GeneratorMenuItem
import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.cardstudio.kit.io.absoluteFile
import com.isycat.cardstudio.kit.io.hasWholePath
import com.isycat.cardstudio.kit.io.isFile
import com.isycat.cardstudio.kit.io.name
import com.isycat.cardstudio.kit.io.parentFile
import com.isycat.cardstudio.kit.io.path
import com.isycat.cardstudio.kit.io.readBytes
import com.isycat.cardstudio.kit.io.readText
import com.isycat.cardstudio.kit.io.writeBytes
import com.isycat.cardstudio.kit.platform.FileDialogs
import com.isycat.cardstudio.kit.platform.Received
import com.isycat.cardstudio.kit.platform.clipboardContents
import com.isycat.cardstudio.kit.platform.copyText
import com.isycat.cardstudio.kit.platform.ioDispatcher
import com.isycat.cardstudio.kit.platform.linkSite
import com.isycat.cardstudio.kit.platform.openExported
import com.isycat.cardstudio.kit.platform.pasteArrivesByItself
import com.isycat.cardstudio.kit.platform.revealFile
import com.isycat.cardstudio.kit.platform.writeLayered
import com.isycat.cardstudio.kit.ui.PreviewView
import com.isycat.cardstudio.kit.ui.pictureFileName
import com.isycat.cardstudio.kit.ui.pictureIndex
import com.isycat.compose.components.StatusBubbleState
import com.isycat.compose.ui.FileTypeFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What a card editor's menu items, buttons and shortcuts do with the cards open ([editor]) and their files: new, open,
 * save, import, paste and drop, and finding a picture's file. New, open and import open a card beside the others, each
 * a document of the generator's ([documents]); the rest act on the card in front. Closing a card that has unsaved work
 * asks first ([question]); anything that goes wrong is shown in [problem] rather than thrown. Dialogs and slow work run
 * in [scope], which is on the UI thread. A game adds what's its own (its pictures, exports and parts) and says what its
 * cards are: [cardFiles], [starter], and how text is imported ([canImport], [importText]).
 */
@Suppress("TooManyFunctions") // One entry point per menu item, button and shortcut.
abstract class CardActions<C : Any>(
    private val editor: CardDocument<C>,
    protected val host: GeneratorHost,
    protected val scope: CoroutineScope,
) {
    /** The "Saved" bubble and the like. */
    val bubbles = StatusBubbleState()

    /** The question asked before unsaved work would be lost, while it's open. */
    var question by mutableStateOf<UnsavedQuestion?>(null)
        private set

    /** Something that went wrong, shown until it's dismissed. */
    var problem by mutableStateOf<Problem?>(null)

    /** Whether the recent cards are being offered (the menu's Open recent). */
    var showingRecent by mutableStateOf(false)

    /** What's running in the background ("Exporting…"), so the buttons that would clash wait for it. */
    var busy by mutableStateOf<String?>(null)
        protected set

    protected val prefs get() = editor.prefs

    init {
        editor.pictures.onWebPictureFailed = { source, problem ->
            host.showStatus(
                "Couldn't use the picture from ${source.substringAfter(
                    "://",
                ).substringBefore('/')}: ${problem.replaceFirstChar(Char::lowercase)}",
            )
        }
    }

    /** The game's own cards, as files: what Save writes and Open reads first. */
    protected abstract val cardFiles: FileTypeFilter

    /** The other files Open offers and Import asks for: cards that other makers saved, read by [importText]. */
    protected abstract val importedFiles: FileTypeFilter

    /** A new card, as New starts it. */
    abstract fun starter(): C

    /** The generator's id ([com.isycat.cardstudio.generator.Generator.id]), which a card link names to open in its tab. */
    protected abstract val generatorId: String

    /** Whether [text] (pasted, dropped or read from a file) is a card [importText] can read. */
    protected abstract fun canImport(text: String): Boolean

    /** Opens the card in [text] as new, unsaved work; [fileName] is the file it came from, if any. */
    protected abstract fun importText(text: String, fileName: String?)

    /** The card's picture stack, which the picture actions edit on the card [CardDocument.shown]. */
    protected abstract val pictureLayers: PictureLayers<C>

    /** The card the exports draw, fixed now; null with no card open. */
    protected abstract fun exported(): ExportedCard?

    /** [card] as Send to sheet adds it, fixed now: one card, or one a face, in order. */
    protected abstract fun sheetCardsOf(card: C): List<ExportedCard>

    /** The cards Send to sheet adds, in order: [sheetCardsOf] the card in front. */
    private fun sentToSheet(): List<ExportedCard> = editor.card?.let(::sheetCardsOf).orEmpty()

    /** Takes pasted or dropped [text] that isn't a card to import; true when it was used. */
    protected open fun receiveText(text: String): Boolean = false

    // New, open and save.

    /** Starts a new card beside the others ([CardDocument.newCard]). */
    fun newCard() = editor.newCard(starter())

    /**
     * Starts a blank card beside the others, as the editor starts with: [CardDocument.fresh], with nothing to save until
     * it's edited, and the offer to open a card or pick a recent one over it.
     */
    fun newBlankCard() = editor.newCard(starter(), blank = true)

    // The cards open, as the generator's documents.

    /**
     * The cards open, as the generator's documents ([com.isycat.cardstudio.generator.Generator.documents]): each named
     * by its title, marked while it has unsaved work, and closable.
     */
    val documents: List<GeneratorDocument>
        get() = editor.cards.filter { it.card != null }.map { GeneratorDocument(it.id, it.title, unsaved = it.dirty) }

    /** The card in front, as [com.isycat.cardstudio.generator.Generator.frontDocument]; null before there's one. */
    val frontDocument: String? get() = editor.front.takeIf { it.card != null }?.id

    /** The card in front's title, as [com.isycat.cardstudio.generator.Generator.documentName]; null before there's one. */
    val frontName: String? get() = editor.front.takeIf { it.card != null }?.title

    /** Whether any card open has unsaved work. */
    val anyUnsaved: Boolean get() = editor.anyDirty

    /** Brings the card [id] to the front, as [com.isycat.cardstudio.generator.Generator.showDocument]. */
    fun showDocument(id: String) = editor.show(id)

    /**
     * Closes the card [id] without asking, as [com.isycat.cardstudio.generator.Generator.closeDocument] (the shell has
     * asked about its unsaved work). Closing the last card leaves none open.
     */
    fun closeDocument(id: String) = editor.close(id)

    /** Saves the card [id] as the shell closes it or itself ([saveForClose]). */
    suspend fun saveDocument(id: String): Boolean = saveForClose(id)

    /** Saves every card with unsaved work, in turn, as [saveForClose] does: false as soon as one isn't saved. */
    suspend fun saveAllForClose(): Boolean = editor.cards.filter { it.dirty }.all { saveForClose(it.id) }

    // Links.

    /** Whether Copy link is offered: where there's a site for the link to open ([linkSite]). */
    val canCopyLink: Boolean get() = linkSite() != null

    /**
     * Copies a link that opens the card in the web app ([CardLinks]). Pictures from the web, and the game's own, go with
     * it; the user's own (files, pasted pictures) don't fit in a link and are left out, which the status bar says.
     */
    fun copyLink() {
        val link = linkSite()?.let(::link) ?: return
        runCatching { copyText(link.address) }
            .onSuccess { host.showStatus(if (link.leftOut) "Link copied. Your own pictures aren't included in links." else "Link copied") }
            .onFailure { report("Couldn't copy the link", it) }
    }

    /** A card's link ([address]), and whether the user's own pictures had to be [leftOut] of it. */
    class Link(val address: String, val leftOut: Boolean)

    /** The link that opens the card at [site], without the user's own pictures; null with no card open. */
    fun link(site: String): Link? {
        val card = editor.card ?: return null
        val own = editor.pictures.sources(card).filterNot(editor.pictures::linkable).toSet()
        val linked = if (own.isEmpty()) card else editor.pictures.without(card, own)
        return Link(CardLinks.link(site, generatorId, editor.files.encode(linked)), own.isNotEmpty())
    }

    /** Opens [card], from a link, as new unsaved work beside the other cards. */
    fun openLinked(card: C) {
        editor.openImported(card, emptyMap())
        host.showStatus("Opened the card from the link")
    }

    /**
     * Closes the card in front, after asking about its unsaved work. Closing the last leaves none open.
     */
    fun closeCard() {
        val id = editor.front.id
        whenSaved { closeDocument(id) }
    }

    /** Asks for cards to open, each beside the others: the game's own, or ones another maker saved. */
    fun open() {
        scope.launch {
            FileDialogs.openFiles("Open card", prefs.cardDir, listOf(cardFiles, importedFiles), multiple = true).forEach(::openFile)
        }
    }

    /** Asks for a card another maker saved, and opens it as a new card. */
    fun importCard() {
        scope.launch {
            val file = FileDialogs.openFiles("Import card", prefs.importDir, listOf(importedFiles)).firstOrNull()
                ?: return@launch
            prefs.importDir = file.parentFile
            importText(runCatching { file.readText() }.getOrDefault(""), file.name)
        }
    }

    fun openRecent(file: LocalFile) {
        showingRecent = false
        openFile(file)
    }

    /**
     * Opens [file] by what it is: a card of the game's own (beside the others, or going to it when it's open already),
     * another maker's (imported as a new card), or a picture for the card in front. A card for the print sheet
     * (`.cscard`, its printed layers alone, not its fields) isn't opened here: it says so, and what to open instead.
     */
    fun openFile(file: LocalFile) {
        when {
            cardFiles.accepts(file.name) -> editor.open(file).onFailure { report("Couldn't open ${file.name}", it) }
            importedFiles.accepts(file.name) -> importText(runCatching { file.readText() }.getOrDefault(""), file.name)
            isPicture(file) -> addPictureFiles(listOf(file))
            file.name.endsWith(".$CSCARD_EXTENSION", ignoreCase = true) -> problem = sheetCardProblem(file)
            else -> problem = Problem("Couldn't open ${file.name}", "It isn't a card or a picture.")
        }
    }

    // A card for the print sheet: what it is, and the game's own card files, which open here.
    private fun sheetCardProblem(file: LocalFile): Problem {
        val own = cardFiles.extensions.joinToString(" or ") { ".$it" }
        return Problem(
            "${file.name} is a card for the print sheet",
            "It holds the card's printed layers, not its fields. Add it to a sheet to print it, or open the card's own $own file to change it.",
        )
    }

    /** Saves to the card's file, or asks where when it has none. [then] runs once it's saved. */
    fun save(then: () -> Unit = {}) {
        val file = editor.file ?: return saveAs(then)
        editor.save(file).onSuccess { saved(then) }.onFailure { report("Couldn't save the card", it) }
    }

    fun saveAs(then: () -> Unit = {}) {
        if (editor.card == null) return
        scope.launch {
            val file = askWhereToSave() ?: return@launch
            editor.save(file).onSuccess { saved(then) }.onFailure { report("Couldn't save the card", it) }
        }
    }

    /** The game's own card files' extension, as the menus name them: `ptcgcard`. */
    val cardExtension: String get() = cardFiles.extensions.first()

    /**
     * Exports a copy of the card as the game's own card file, with its pictures inside it so it opens anywhere, asking
     * where. The card stays open as it was, its own file unchanged.
     */
    fun exportCard() {
        if (editor.card == null) return
        scope.launch {
            val name = "${suggestedName()}.$cardExtension"
            val file = FileDialogs.saveFile("Export card", prefs.exportDir ?: prefs.cardDir, name, cardFiles) ?: return@launch
            prefs.exportDir = file.parentFile
            withContext(ioDispatcher) { editor.exportCopy(file) }
                .onSuccess {
                    host.showStatus("Exported ${file.name}")
                    bubbles.show("Exported", Icons.Rounded.Check)
                }.onFailure { report("Couldn't export ${file.name}", it) }
        }
    }

    /**
     * Saves the card [id] (the one in front by default) before it or cardSTUDIO closes, bringing it to the front to ask
     * where when it has no file yet: true once saved, false if it was cancelled or failed.
     */
    suspend fun saveForClose(id: String = editor.front.id): Boolean {
        val open = editor.cards.firstOrNull { it.id == id } ?: return true
        editor.show(id)
        val file = open.file ?: askWhereToSave() ?: return false
        return editor.save(open, file).onFailure { report("Couldn't save the card", it) }.isSuccess
    }

    private suspend fun askWhereToSave(): LocalFile? {
        val name = editor.file?.name ?: "${suggestedName()}.${cardFiles.extensions.first()}"
        return FileDialogs.saveFile("Save card as", editor.file?.parentFile ?: prefs.cardDir, name, cardFiles)
    }

    private fun saved(then: () -> Unit) {
        bubbles.show("Saved", Icons.Rounded.Check)
        then()
    }

    /** A file name for the card, from its name: its words, no symbols, no characters files can't have. */
    abstract fun suggestedName(): String

    // Pictures, paste and drop.

    /**
     * Asks for one picture and gives its source (as the card stores it) to [use], saying in the status bar which was
     * used, or why it can't be (a file that isn't a picture this can read), leaving the card as it was.
     */
    fun choosePicture(title: String, use: (String) -> Unit) {
        scope.launch { pickPictures(title, multiple = false).firstOrNull()?.let { usePicked(it, use) } }
    }

    /** Gives the source of [file], picked for a picture, to [use] when it's one this can read, and says how it went. */
    internal fun usePicked(file: LocalFile, use: (String) -> Unit) {
        runCatching {
            val source = sourceFor(file)
            checkNotNull(editor.pictures.picture(source)) { "it isn't a picture cardSTUDIO can read (PNG, JPEG, WebP, GIF or BMP)" }
            use(source)
            // Read afresh and drawn again, even where it's the source the card already named (the same file picked again).
            editor.pictures.reload(source)
        }.onSuccess { host.showStatus("Using ${file.name}") }
            .onFailure { host.showStatus("Couldn't use ${file.name}: ${it.message ?: "it couldn't be read"}") }
    }

    /** Asks for pictures, from the folder pictures last came from. */
    protected suspend fun pickPictures(title: String, multiple: Boolean): List<LocalFile> {
        val files = FileDialogs.openFiles(title, prefs.artDir, listOf(PICTURES), multiple = multiple)
        files.firstOrNull()?.parentFile?.let { prefs.artDir = it }
        return files
    }

    /**
     * [file] as a picture's source: its whole path, or where files have no whole path (the browser), the picture itself,
     * kept in memory until the card is saved.
     */
    protected fun sourceFor(file: LocalFile): String = if (file.hasWholePath) {
        editor.pictures.paths.pathFor(
            file,
        )
    } else {
        editor.pictures.addPending(file.name, file.readBytes(), cardSources())
    }

    // Every picture the open card names.
    private fun cardSources(): List<String> = editor.card?.let(editor.pictures::sources).orEmpty()

    /** Asks for pictures to add on top of the card's picture stack. */
    fun addPicture() {
        if (editor.card == null) return
        scope.launch { addPictureFiles(pickPictures("Add artwork", multiple = true)) }
    }

    /**
     * Adds [files] on top of the picture stack, as dropping them on the card does, and picks the last. Starts a card when
     * none is open.
     */
    protected open fun addPictureFiles(files: List<LocalFile>) {
        if (files.isEmpty()) return
        if (editor.card == null) editor.newCard(starter())
        val sources = files.map(::sourceFor)
        editor.edit(name = if (sources.size == 1) "Add picture" else "Add pictures") { pictureLayers.added(it, sources) }
        pickTopPicture()
    }

    /** Adds the picture kept in memory as [source] (pasted) on top of the picture stack, and picks it. */
    protected open fun addPastedPicture(source: String) {
        editor.edit(name = "Add picture") { pictureLayers.added(it, listOf(source)) }
        pickTopPicture()
    }

    private fun pickTopPicture() {
        val shown = editor.shown ?: return
        editor.pick("art:${pictureLayers.count(shown) - 1}")
    }

    fun removePicture(index: Int) {
        editor.edit(name = "Remove picture") { pictureLayers.removed(it, index) }
        if (editor.picked == "art:$index") editor.picked = null
    }

    /** Moves picture [index] [by] places in the stack; a positive [by] moves it up. Keeps it picked. */
    fun restackPicture(index: Int, by: Int) {
        val shown = editor.shown ?: return
        val to = (index + by).coerceIn(0, pictureLayers.count(shown) - 1)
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

    /** Pastes what the clipboard holds: a card to import, card files, or a picture. */
    fun paste() {
        val contents = clipboardContents()
        if (contents == null) problem = NOTHING_TO_PASTE else paste(contents)
    }

    /** Takes what [read] reads of what was pasted, as [paste] takes the clipboard. */
    fun paste(read: () -> Received?) {
        if (!receive(read)) problem = NOTHING_TO_PASTE
    }

    /**
     * The paste key, when nothing focused took it: pastes, and says whether the key is used up. In the browser it isn't:
     * the browser goes on to send what's pasted, which the preview takes ([ReceivePageTransfers]).
     */
    fun pasteKey(): Boolean {
        if (pasteArrivesByItself) return false
        paste()
        return true
    }

    /** Takes what [read] reads of something dropped on the editor (or pasted the platform's own way), as [drop] does. */
    fun drop(read: () -> Received?) {
        if (!receive(read)) problem = Problem("Couldn't use what was dropped", "Drop a card file or a picture.")
    }

    /** Takes what a paste or drop brought (read by [read]): card files, a picture, or text. True when it was used. */
    private fun receive(read: () -> Received?): Boolean = runCatching {
        val received = read()
        val files = received?.files
        val text = received?.text
        when {
            received == null -> false
            files != null -> {
                // Each card opens beside the others; pictures join whichever is in front then.
                files.filterNot(::isPicture).forEach(::openFile)
                addPictureFiles(files.filter(::isPicture))
                files.isNotEmpty()
            }
            received.png != null -> {
                addPastedImage(received.png)
                true
            }
            text != null && canImport(text) -> {
                importText(text, null)
                true
            }
            text != null && isWebAddress(text) -> {
                addWebPicture(text.trim())
                true
            }
            text != null -> receiveText(text)
            else -> false
        }
    }.getOrDefault(false)

    private fun addPastedImage(bytes: ByteArray) {
        if (editor.card == null) editor.newCard(starter())
        addPastedPicture(editor.pictures.addPending("pasted.png", bytes, cardSources()))
    }

    // A picture by its web address (pasted, or dragged from another page): the card names the address itself, so the
    // picture is fetched from there wherever the card's opened, its link too.
    private fun addWebPicture(address: String) {
        if (editor.card == null) editor.newCard(starter())
        addPastedPicture(address)
    }

    // A web address alone: what's pasted or dropped for a picture, rather than text for a field.
    private fun isWebAddress(text: String): Boolean = text.trim().let { editor.pictures.paths.isWeb(it) && it.none(Char::isWhitespace) }

    /**
     * Reads every picture the card takes from a file or the web again, as after they were changed elsewhere.
     * Pictures are only ever read again when asked: a file changing on its own never changes the card.
     */
    fun reloadPictures() {
        val card = editor.card ?: return
        reload(editor.pictures.sources(card).distinct())
    }

    /** Reads the picture at [source] again. */
    fun reloadPicture(source: String) = reload(listOf(source))

    private fun reload(sources: List<String>) {
        val pictures = editor.pictures
        val reloading = sources.filter(pictures::canReload)
        if (reloading.isEmpty()) {
            host.showStatus("No pictures to reload: pasted pictures are read from their file once the card is saved")
            return
        }
        reloading.forEach(pictures::reload)
        val missing = reloading.mapNotNull(pictures::fileOf).filterNot { it.isFile }
        if (missing.isEmpty()) {
            host.showStatus(if (reloading.size == 1) "Reloaded ${pictureFileName(reloading[0])}" else "Reloaded ${reloading.size} pictures")
            bubbles.show("Reloaded", Icons.Rounded.Check)
        } else {
            problem =
                Problem(
                    if (missing.size == 1) "Couldn't find a picture" else "Couldn't find ${missing.size} pictures",
                    missing.joinToString("\n") { it.path } + "\n\nReplace them from the picture's menu, or put the files back and reload.",
                )
        }
    }

    /** Shows [file] in the system's file manager, picked out where the system can. */
    fun reveal(file: LocalFile) {
        scope.launch {
            withContext(ioDispatcher) { runCatching { revealFile(file) } }.onFailure { report("Couldn't show ${file.name}", it) }
        }
    }

    /** Copies [file]'s whole path, to paste elsewhere. */
    fun copyPath(file: LocalFile) {
        runCatching { copyText(file.path) }
            .onSuccess { host.showStatus("Copied ${file.path}") }
            .onFailure { report("Couldn't copy the path", it) }
    }

    // Unsaved work.

    /**
     * Runs [action] once the card in front's unsaved work is saved or let go, asking which first; straight away when
     * there's none.
     */
    fun whenSaved(action: () -> Unit) {
        if (!editor.dirty) return action()
        question = UnsavedQuestion(editor.title, action)
    }

    fun answer(choice: UnsavedChoice) {
        val asked = question ?: return
        question = null
        when (choice) {
            UnsavedChoice.SAVE -> save(asked.then)
            UnsavedChoice.DISCARD -> asked.then()
            UnsavedChoice.CANCEL -> Unit
        }
    }

    // The menu, the shortcuts and undo, as the generator gives them to the shell.

    /**
     * The card's file commands, for the shell's menu and the preview's file menu, with the game's [extra] items last.
     * Copy link is offered only where links can be made, and Send to sheet only where there's a sheet.
     */
    fun menuItems(extra: List<GeneratorMenuItem> = emptyList()): List<GeneratorMenuItem> {
        val hasCard = editor.card != null
        val idle = busy == null
        val hasPictures = editor.card?.let { editor.pictures.sources(it).isNotEmpty() } == true
        return listOfNotNull(
            GeneratorMenuItem("New card", ::newCard, "Ctrl+N", Icons.AutoMirrored.Filled.NoteAdd),
            GeneratorMenuItem("Open card…", ::open, "Ctrl+O", Icons.Default.FolderOpen),
            GeneratorMenuItem("Open recent…", { showingRecent = true }, null, Icons.Default.History, prefs.recentCards.isNotEmpty()),
            GeneratorMenuItem("Save", { save() }, "Ctrl+S", Icons.Default.Save, hasCard),
            GeneratorMenuItem("Save as…", { saveAs() }, "Ctrl+Shift+S", Icons.Default.SaveAs, hasCard),
            GeneratorMenuItem("Close card", ::closeCard, "Ctrl+W", Icons.Default.Close, hasCard && !editor.fresh),
            GeneratorMenuItem("Import…", ::importCard, null, Icons.Outlined.FileDownload),
            GeneratorMenuItem("Reload pictures", ::reloadPictures, "Ctrl+R", Icons.Default.Refresh, hasPictures),
            GeneratorMenuItem("Export PNG…", ::exportPng, "Ctrl+E", Icons.Outlined.Image, hasCard && idle),
            GeneratorMenuItem("Export .psd…", { exportLayered(PSDS) }, null, Icons.Outlined.Layers, hasCard && idle),
            GeneratorMenuItem("Export .afphoto…", { exportLayered(AFPHOTOS) }, null, Icons.Outlined.Layers, hasCard && idle),
            GeneratorMenuItem("Export .cscard…", ::exportCardFile, null, Icons.Default.SaveAlt, hasCard && idle),
            GeneratorMenuItem("Export .$cardExtension…", ::exportCard, null, Icons.Outlined.Description, hasCard && idle),
            GeneratorMenuItem("Copy link", ::copyLink, null, Icons.Default.Link, hasCard).takeIf { canCopyLink },
            GeneratorMenuItem("Send to sheet", ::sendToSheet, null, Icons.AutoMirrored.Filled.Send, hasCard && idle).takeIf { hasSheet },
        ) + extra
    }

    /** Undo and redo for the card in front, which the shell's menu and Ctrl+Z/Y use. */
    val history: GeneratorHistory =
        object : GeneratorHistory {
            override val canUndo: Boolean get() = editor.canUndo
            override val canRedo: Boolean get() = editor.canRedo
            override val undoDepth: Int get() = editor.undoDepth
            override val undoName: String? get() = editor.undoName

            override fun undo() = editor.undo()

            override fun redo() = editor.redo()
        }

    /**
     * The tab's shortcuts, for keys no field took: the file commands, paste and zoom ([view]) with Ctrl or Cmd; Delete
     * while the preview has focus ([previewFocused]); and Escape, which closes the editor on the card or clears the pick.
     */
    fun onKey(event: KeyEvent, view: PreviewView, previewFocused: Boolean): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        if (event.isCtrlPressed || event.isMetaPressed) return commandKey(event, view)
        return when {
            previewFocused && (event.key == Key.Delete || event.key == Key.Backspace) -> deletePicked()
            event.key == Key.Escape && editor.onCard.field != null -> done { editor.onCard.close() }
            event.key == Key.Escape && editor.picked != null -> done { editor.picked = null }
            else -> false
        }
    }

    // Ctrl (or Cmd) with [event]'s key: the file commands, paste and zoom.
    private fun commandKey(event: KeyEvent, view: PreviewView): Boolean = when (event.key) {
        Key.N -> done { newCard() }
        Key.W -> done { closeCard() }
        Key.E -> done { exportPng() }
        Key.R -> done { reloadPictures() }
        Key.O -> done { open() }
        Key.S -> done { if (event.isShiftPressed) saveAs() else save() }
        Key.V -> pasteKey()
        Key.Equals, Key.Plus, Key.NumPadAdd -> done { view.zoomIn() }
        Key.Minus, Key.NumPadSubtract -> done { view.zoomOut() }
        Key.Zero, Key.NumPad0 -> done { view.fit() }
        else -> false
    }

    private inline fun done(block: () -> Unit): Boolean {
        block()
        return true
    }

    // Exports and the sheet.

    /** Whether there's a sheet to send cards to: in cardSTUDIO on the desktop. */
    val hasSheet: Boolean get() = host.sheet != null

    /** Saves the card as a PNG at full print size, transparent where nothing is drawn, and opens it. */
    fun exportPng() = export("Export PNG", PNGS) { card, file ->
        val png = card.png()
        withContext(ioDispatcher) { file.writeBytes(png) }
    }

    /** Saves the card as a layered picture of [filter]'s type ([PSDS], [AFPHOTOS]), one layer per part, and opens it. */
    fun exportLayered(filter: FileTypeFilter) = export("Export ${filter.extensions.first()}", filter) { card, file ->
        val picture = card.layers()
        withContext(ioDispatcher) { writeLayered(file, picture.width, picture.height, picture.parts) }
    }

    /** Saves the card as a `.cscard` file, the file cardSTUDIO's sheet opens, asking where. */
    fun exportCardFile() {
        val card = exported() ?: return
        if (busy != null) return
        scope.launch {
            val name = "${suggestedName()}.$CSCARD_EXTENSION"
            val file = FileDialogs.saveFile("Export card", prefs.exportDir ?: prefs.cardDir, name, CSCARDS) ?: return@launch
            prefs.exportDir = file.parentFile
            sheetCards(listOf(card), "Exporting…") { cards ->
                withContext(ioDispatcher) { host.writeCardFile(file, cards.single()) }
                host.showStatus("Exported ${file.name}")
                bubbles.show("Exported", Icons.Rounded.Check)
            }
        }
    }

    /**
     * The card in [file], one of the game's own card files, drawn for the sheet as Send to sheet draws it, without
     * opening it: each layer's source is [file]. Fails with the reason when it can't be read.
     */
    suspend fun sheetCards(file: LocalFile): List<GeneratorCard> {
        val whole = file.absoluteFile
        val card = withContext(ioDispatcher) {
            editor.files.read(whole).let { card -> whole.parentFile?.let { editor.files.withWholePaths(card, it) } ?: card }
        }
        return sheetCardsOf(card).map { it.sheetCard(whole.takeIf { it.hasWholePath }?.path) }
    }

    /** Adds the cards [sentToSheet] gives to the end of the sheet. */
    fun sendToSheet() {
        val cards = sentToSheet().ifEmpty { return }
        val sheet = host.sheet ?: return
        if (busy != null) return
        scope.launch {
            sheetCards(cards, "Sending…") { sent ->
                sent.forEach { sheet.addCard(it) }
                host.showStatus("Sent ${sent.joinToString(" and ") { it.name }} to the sheet")
                bubbles.show("Sent to the sheet", Icons.Rounded.Check)
            }
        }
    }

    /**
     * Asks where to save the card as [filter]'s type, [writes] it there in the background, then opens it in the system's
     * app for that type. Failures are reported.
     */
    // Drawing can fail as reading a picture or allocating memory can, and writing as a disk can.
    @Suppress("TooGenericExceptionCaught")
    private fun export(title: String, filter: FileTypeFilter, writes: suspend (ExportedCard, LocalFile) -> Unit) {
        val card = exported() ?: return
        if (busy != null) return
        scope.launch {
            val name = "${suggestedName()}.${filter.extensions.first()}"
            val file = FileDialogs.saveFile(title, prefs.exportDir ?: prefs.cardDir, name, filter) ?: return@launch
            prefs.exportDir = file.parentFile
            busy = "Exporting…"
            try {
                writes(card, file)
                host.showStatus("Exported ${file.name}")
                bubbles.show("Exported", Icons.Rounded.Check)
                withContext(ioDispatcher) { openExported(file) }
                    .onFailure { host.showStatus("Exported ${file.name}, but couldn't open it: ${it.message ?: it::class.simpleName}") }
            } catch (e: Exception) {
                report("Couldn't export ${file.name}", e)
            } finally {
                busy = null
            }
        }
    }

    // Renders [cards] for the sheet, showing [doing] meanwhile, and passes them to [use]. Failures are reported.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun sheetCards(cards: List<ExportedCard>, doing: String, use: suspend (List<GeneratorCard>) -> Unit) {
        busy = doing
        try {
            // The card's file path, where it has one (not in the browser).
            val source = editor.file?.takeIf { it.hasWholePath }?.path
            use(cards.map { it.sheetCard(source) })
        } catch (e: Exception) {
            report("Couldn't make the card's layers", e)
        } finally {
            busy = null
        }
    }

    /** Shows what went wrong, under [title]. */
    protected fun report(title: String, error: Throwable) {
        problem = Problem(title, error.message ?: error::class.simpleName.orEmpty())
    }

    companion object {
        private val NOTHING_TO_PASTE = Problem("Nothing to paste", "The clipboard has no card or picture.")
        const val CSCARD_EXTENSION = "cscard"
        val PICTURES = FileTypeFilter("Pictures", "png", "jpg", "jpeg", "jfif", "jpe", "webp", "bmp", "gif")
        val CSCARDS = FileTypeFilter("cardSTUDIO cards", CSCARD_EXTENSION)
        val PNGS = FileTypeFilter("PNG pictures", "png")
        val PSDS = FileTypeFilter("Photoshop pictures, with layers", "psd")
        val AFPHOTOS = FileTypeFilter("Affinity Photo pictures, with layers", "afphoto")

        fun isPicture(file: LocalFile): Boolean = PICTURES.accepts(file.name)

        /** A file name from a card's [name]: its words, no characters files can't have; "card" when there are none. */
        fun fileNameFor(name: String): String =
            name.trim().replace(Regex("""[\\/:*?"<>|]+"""), "").replace(Regex("\\s+"), " ").ifBlank { "card" }

        /** [this] with the item at [from] moved to [to]. */
        fun <T> List<T>.moved(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }
    }
}
