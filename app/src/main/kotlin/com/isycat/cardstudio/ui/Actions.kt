package com.isycat.cardstudio.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.KeyEvent
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.Card
import com.isycat.cardstudio.core.CardFile
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerTag
import com.isycat.cardstudio.io.CardClipboard
import com.isycat.cardstudio.io.CardFileReader
import com.isycat.cardstudio.io.CardIo
import com.isycat.cardstudio.io.Dialogs
import com.isycat.cardstudio.io.FileTypes
import com.isycat.cardstudio.io.Incoming
import com.isycat.cardstudio.io.ProjectIo
import com.isycat.cardstudio.io.Received
import com.isycat.cardstudio.io.Transfers
import com.isycat.cardstudio.plugin.Exporter
import com.isycat.cardstudio.plugin.MicroApp
import com.isycat.cardstudio.plugin.MicroAppDocument
import com.isycat.cardstudio.plugin.MicroAppFileType
import com.isycat.cardstudio.plugin.MicroAppHost
import com.isycat.cardstudio.plugin.MicroAppMenuItem
import com.isycat.cardstudio.plugin.PluginApi
import com.isycat.cardstudio.plugin.UndoHistory
import com.isycat.cardstudio.plugins.PluginEntry
import com.isycat.cardstudio.plugins.PluginManager
import com.isycat.compose.components.StatusBubbleState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import toolkit.appshell.keys.KeyDeclaration
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.io.File

/** How far an export has got, from 0 to 1, and what it's doing, e.g. "Writing sheet 2 of 4…". */
data class ExportProgress(val fraction: Float, val text: String? = null)

/** A dialog an exporter asked for, shown until [close] is called with its result, or null to cancel. */
class ExportDialog(val content: @Composable (close: (Any?) -> Unit) -> Unit, val close: (Any?) -> Unit)

/**
 * User actions that go through dialogs, the clipboard, drag and drop or the disk before touching one project, [state].
 * Dialogs and slow work (reading, exporting) run in [scope], off the UI thread where they'd block it, and report back
 * through [AppState.status].
 */
@Suppress("TooManyFunctions") // One entry point per toolbar button and shortcut.
class Actions(
    /** The project the actions act on. */
    val state: AppState,
    private val dialogs: Dialogs,
    private val scope: CoroutineScope,
    /** The plugins loaded: their exporters and card files. */
    val plugins: PluginManager,
    /** How the exporters are ranked for the export button, as the person set it. */
    val priorities: ExportPriorities,
    /** What a plugin tab is given of the app. */
    private val hostOf: (MicroApp) -> MicroAppHost,
    /** Opens a plugin's card file for editing in its tab; false where none takes it ([openInTool]). */
    private val openCardFile: (File) -> Boolean = { false },
    /** Opens a project file in a tab of its own; the host does it. */
    private val openProject: (File) -> Unit = {},
    /** The keys a command has now, as the person set them, for tooltips; null where it has none. */
    val keyLabel: (KeyDeclaration) -> String? = { null },
) {
    /** How far the running export has got, while one runs and says. */
    var exportProgress by mutableStateOf<ExportProgress?>(null)
        private set

    /** From pressing Export until it's done, the folder picker included, so another press can't start a second one. */
    var exporting by mutableStateOf(false)
        private set

    /** The id of the exporter whose export is running, whose button shows that it's exporting. */
    var runningExport by mutableStateOf<String?>(null)
        private set

    /** The dialog the running export is waiting on, if any. */
    var exportDialog by mutableStateOf<ExportDialog?>(null)
        private set

    /** Projects opened or saved lately, newest first, for the empty sheet to offer. */
    val recentProjects: List<File> get() = dialogs.recentProjects

    /** Opens a project from [recentProjects] in a tab of its own. */
    fun openRecent(file: File) = openProject(file)

    /** The view of the sheet: its zoom and measuring. */
    val view = SheetView()

    /** The last thing worth telling the user, on the status bar, whether or not a project is open. */
    var status: String?
        get() = state.status
        set(value) {
            state.status = value
        }

    // Its label follows the project in front, or a blank one while none is open; it only exports the project in front.
    private val pngExport = PngExport({ state }, dialogs, onSheet = ::showSheetProgress)

    // The UI's dispatcher, without the scope's job, for an exporter's thread to change what the UI shows.
    private val ui get() = scope.coroutineContext.minusKey(Job)

    fun selectAll() {
        state.selectAll()
    }

    fun clearSelection() {
        state.clearSelection()
    }

    fun removeSelected() {
        state.removeCards(state.selected)
    }

    /** [read] from a plugin, or null when the plugin fails: a plugin's bug shouldn't take the app down with it. */
    private fun <T> safely(read: () -> T): T? = runCatching(read).onFailure {
        status = "A plugin failed: ${it.message ?: it.javaClass.simpleName}"
    }.getOrNull()

    /** Brief confirmations popped up over the window, such as "Saved". */
    val bubbles = StatusBubbleState()

    /** What's running in the background, e.g. "Saving…", so the buttons that would clash are disabled. */
    var busy by mutableStateOf<String?>(null)
        private set

    fun addFromFiles() {
        scope.launch { accept(load(dialogs.pickImages(cardFileTypes = pluginFileTypes)), ::addCards) }
    }

    private val clipboard = CardClipboard()

    /** Copies the selected cards, to paste here (in this project or another) with [paste]. */
    fun copySelected() {
        val cards = state.cards.filter { it.id in state.selected }
        if (cards.isEmpty()) return
        clipboard.copy(cards)
        state.status = "Copied ${cards.size.plural("card")}"
    }

    /** Copies the selected cards and removes them, to paste elsewhere with [paste]. */
    fun cutSelected() {
        val cards = state.cards.filter { it.id in state.selected }
        if (cards.isEmpty()) return
        clipboard.copy(cards)
        state.removeCards(state.selected)
        state.status = "Cut ${cards.size.plural("card")}"
    }

    /** Pastes the cards last copied here, while they're still what's on the clipboard, or else its images as new cards. */
    fun paste() {
        val cards = clipboard.cards() ?: return receive(Transfers::fromClipboard, ::addCards)
        state.pasteCards(cards)
        state.status = "Pasted ${cards.size.plural("card")}"
    }

    fun drop(transferable: Transferable) = receive({ Transfers.read(transferable) }, ::addCards)

    /** Adds images, or the layers of `.cscard` cards, to the card [cardId]. */
    fun addLayerFromFile(cardId: Long) {
        scope.launch { accept(load(dialogs.pickImages("Add layer", pluginFileTypes))) { addLayers(cardId, it) } }
    }

    fun pasteLayer(cardId: Long) = receive(Transfers::fromClipboard) { addLayers(cardId, it) }

    fun dropLayer(cardId: Long, transferable: Transferable) = receive({ Transfers.read(transferable) }) { addLayers(cardId, it) }

    /**
     * Exports [card] as a `.cscard` file, or, when it's one of several selected cards, each of them into a folder.
     * Their images go inside, so the cards open anywhere.
     */
    fun exportCard(card: Card) {
        val cards = if (card.id in state.selected) state.cards.filter { it.id in state.selected } else listOf(card)
        scope.launch {
            if (cards.size == 1) {
                val file = dialogs.pickCardToSave(CardIo.nameFor(card)) ?: return@launch
                writeCards(listOf(card to file), "Exported ${file.name}")
            } else {
                val dir = dialogs.pickCardsDir(cards.size) ?: return@launch
                val taken = mutableSetOf<String>()
                val files =
                    cards.map { each ->
                        val name = CardIo.nameFor(each)
                        val file =
                            generateSequence(1) { it + 1 }
                                .map { File(dir, if (it == 1) "$name.${CardFile.EXTENSION}" else "$name ($it).${CardFile.EXTENSION}") }
                                .first { !it.exists() && taken.add(it.name.lowercase()) }
                        each to file
                    }
                writeCards(files, "Exported ${cards.size} cards to ${dir.absolutePath}")
            }
        }
    }

    private fun writeCards(cards: List<Pair<Card, File>>, done: String) = background("Exporting ${cards.size.plural("card")}…") {
        val result = withContext(Dispatchers.IO) { runCatching { cards.forEach { (card, file) -> CardIo.write(card, file) } } }
        status = result.fold({ done }, { "Couldn't export: ${it.message}" })
    }

    /** Shows [file] in the file manager: selected in Explorer on Windows, its folder opened elsewhere. */
    fun reveal(file: File) {
        runCatching {
            if (System.getProperty("os.name").startsWith("Windows")) {
                ProcessBuilder("explorer.exe", "/select,${file.absolutePath}").start()
            } else {
                Desktop.getDesktop().open(file.parentFile)
            }
        }.onFailure { status = "Couldn't show ${file.path}: ${it.message}" }
    }

    /**
     * Opens a layer's source [file] to change it: a plugin tab's card file in that tab ([openInTool]), anything else in
     * the system's app for it.
     */
    fun editSource(file: File) {
        if (openInTool(file)) return
        if (!file.isFile) {
            status = "Couldn't open ${file.path}: it isn't there"
            return
        }
        runCatching { Desktop.getDesktop().open(file) }.onFailure { status = "Couldn't open ${file.path}: ${it.message}" }
    }

    /** [card]'s own file, where a plugin tab made it: the first of its layers' sources that a tab opens ([toolFor]). */
    fun cardFileOf(card: Card): File? = card.layers.firstNotNullOfOrNull { layer -> layer.image.file?.takeIf { toolFor(it) != null } }

    /** Puts [file]'s full path on the clipboard. */
    fun copyPath(file: File) = copyText(file.absolutePath)

    /** Puts a web image's address on the clipboard. */
    fun copyAddress(url: String) = copyText(url)

    private fun copyText(text: String) {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
        status = "Copied $text"
    }

    /** Every way to export: the app's own PNGs, then the plugins' exporters. */
    val exporters: List<Exporter> get() = listOf(pngExport) + plugins.exporters.map { it.exporter }

    /** Where [exporter] comes from, as Settings says it: a plugin's name and version, or null for the app's own. */
    fun sourceOf(exporter: Exporter): String? = plugins.exporters.firstOrNull { it.exporter === exporter }?.plugin?.label

    /** [exporter]'s priority for the export button: the user's, when they changed it, or its own. */
    fun priorityOf(exporter: Exporter): Double = priorities.priorityOf(exporter)

    /** The exporters that share the export button, highest priority first (see [Exporter]). */
    val buttonExporters: List<Exporter> get() = buttonExporters(exporters, ::priorityOf)

    /** The exporters in the menu beside the button, highest priority first. */
    val menuExporters: List<Exporter>
        get() {
            val onButton = buttonExporters.toSet()
            return byPriority(exporters, ::priorityOf).filter { it !in onButton }
        }

    /** Runs the first exporter on the export button, as the Export shortcut does. */
    fun exportAll() {
        buttonExporters.firstOrNull()?.let(::export)
    }

    /** Exports [tag]'s PNG on its own. */
    fun export(tag: LayerTag) = export(PngExport({ state }, dialogs, only = tag, onSheet = ::showSheetProgress))

    /**
     * Runs [exporter] on the project as it is now, off the UI thread. The export buttons are disabled from the press
     * until it's done, and what it throws is shown in the status bar.
     */
    fun export(exporter: Exporter) {
        if (exporting || state.cards.isEmpty()) return
        exporting = true
        runningExport = exporter.id
        scope.launch {
            try {
                val host = AppExportHost(state, dialogs, this@Actions, scope, exporter.id)
                withContext(Dispatchers.Default) { exporter.export(host) }
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Throwable,
            ) {
                // A plugin's exporter can fail any way at all; the app carries on and says so.
                status = "Export failed: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                exporting = false
                runningExport = null
                exportProgress = null
                exportDialog?.close?.invoke(null)
            }
        }
    }

    /** Shows [content] as a dialog for the running export and waits for its result; null when it's cancelled. */
    suspend fun <T : Any> showDialog(content: @Composable (close: (T?) -> Unit) -> Unit): T? {
        val answer = CompletableDeferred<Any?>()
        val dialog =
            ExportDialog(
                content = { close ->
                    @Suppress("UNCHECKED_CAST")
                    content { result: T? -> close(result) }
                },
                close = { answer.complete(it) },
            )
        withContext(ui) { exportDialog = dialog }
        try {
            @Suppress("UNCHECKED_CAST")
            return answer.await() as T?
        } finally {
            withContext(NonCancellable + ui) { if (exportDialog === dialog) exportDialog = null }
        }
    }

    /** Shows the running export at [fraction] of the way. */
    fun showExportProgress(fraction: Float) {
        if (exporting) exportProgress = ExportProgress(fraction)
    }

    private fun showSheetProgress(done: Int, total: Int) {
        scope.launch {
            if (!exporting) return@launch
            val shown = total.coerceAtLeast(1)
            exportProgress =
                ExportProgress(if (total == 0) 0f else done.toFloat() / total, "Writing sheet ${minOf(done + 1, shown)} of $shown…")
        }
    }

    /**
     * Reads the picked image and card files off the UI thread; full-size card images take a moment each, and a plugin's
     * card file is drawn.
     */
    private suspend fun load(files: List<File>): Incoming = if (files.isEmpty()) {
        Incoming(emptyList(), emptyList())
    } else {
        withContext(Dispatchers.IO) {
            Transfers.fromFiles(files, pluginCardFiles)
        }
    }

    /**
     * Takes what a paste or drop holds now, and adds it: straight away when it's image data, or after reading its
     * files and downloading its addresses in the background.
     */
    private fun receive(read: () -> Received, add: (Incoming) -> Unit) {
        val received = runCatching(read).getOrElse { Received(failures = listOf(it.message ?: "Couldn't read")) }
        if (!received.isSlow) return accept(received.now(), add)
        received.urls.firstOrNull()?.let { status = "Downloading ${ImageSource.FromWeb(it).label}…" }
        received.files.firstOrNull(pluginCardFiles::reads)?.let { status = "Drawing ${it.name}…" }
        scope.launch { accept(withContext(Dispatchers.IO) { received.load(pluginCardFiles) }, add) }
    }

    /** What [tool] is given of the app. */
    fun hostFor(tool: MicroApp): MicroAppHost = hostOf(tool)

    /** The plugin tabs' own file types, each with the tab's name, for the file pickers. */
    private val pluginFileTypes: List<MicroAppFileType>
        get() = plugins.microApps.flatMap { safely { it.fileTypes }.orEmpty() }

    /** The plugin tab whose own files ([MicroApp.fileTypes]) [file] is one of, if any. */
    fun toolFor(file: File): MicroApp? = plugins.microApps.firstOrNull { tool ->
        safely { tool.fileTypes }.orEmpty().any { it.extension.equals(file.extension, ignoreCase = true) }
    }

    /** The plugins' card files, drawn by their tabs for the sheet, on the UI thread as a tab's work is. */
    private val pluginCardFiles = object : CardFileReader {
        override fun reads(file: File) = toolFor(file) != null

        override suspend fun read(file: File): List<Card> {
            val tool = checkNotNull(toolFor(file)) { "No plugin opens .${file.extension} files" }
            val cards = withContext(ui) { tool.sheetCards(file, hostFor(tool)) }
            check(cards.isNotEmpty()) { "${tool.title} drew no card from it" }
            return cards.map { it.toCard() }
        }
    }

    /**
     * Reloads the images of the cards [ids] (only layer [layerIndex] of each, when given) from their files and web
     * addresses ([AppState.reload]). A card file a plugin draws is drawn again first, in the background, so a card
     * edited in its tab comes back as it is now.
     */
    fun reload(ids: Set<Long>, layerIndex: Int? = null) {
        val files = state.cardFilesToReload(ids, layerIndex, pluginCardFiles::reads)
        fun reload(redrawn: Map<File, Result<List<Card>>>) =
            if (layerIndex == null) state.reload(ids, redrawn) else ids.forEach { state.reloadImage(it, layerIndex, redrawn) }
        if (files.isEmpty()) return reload(emptyMap())
        background("Drawing ${files.size.plural("card")} again…") {
            reload(files.associateWith { file -> withContext(Dispatchers.IO) { readCardFile(file) } })
        }
    }

    fun reloadAll() {
        reload(state.cards.map { it.id }.toSet())
    }

    fun reloadSelected() {
        reload(state.selected)
    }

    // The cards in [file], a plugin's card file, or why they couldn't be drawn.
    @Suppress("TooGenericExceptionCaught") // A plugin's drawing can fail as reading a file or a picture can.
    private suspend fun readCardFile(file: File): Result<List<Card>> = try {
        Result.success(pluginCardFiles.read(file))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failed: Exception) {
        Result.failure(failed)
    }

    /**
     * Opens [file], one of a plugin tab's own files ([toolFor]), in that tab for editing, and shows the tab. False when
     * no plugin opens it.
     */
    fun openInTool(file: File): Boolean = toolFor(file) != null && openCardFile(file)

    private fun background(label: String, work: suspend () -> Unit) {
        if (busy != null) return
        busy = label
        status = label
        scope.launch {
            try {
                work()
            } finally {
                busy = null
            }
        }
    }

    /** Each image becomes a card, and the cards from card files follow them, undone together. */
    private fun addCards(incoming: Incoming) {
        val count = incoming.images.size + incoming.cards.size
        state.step(if (count == 1) "Add card" else "Add cards") {
            state.addCards(incoming.images)
            state.importCards(incoming.cards)
        }
    }

    /** Several images, or a card file's layers with their tags, added to one card at once are undone together. */
    private fun addLayers(cardId: Long, incoming: Incoming) {
        state.step("Add images") {
            incoming.images.forEach { state.addLayer(cardId, it) }
            incoming.cards.flatMap { it.layers }.forEach { state.addLayer(cardId, it.image, it.tag, it.tagSetByUser, it.settings) }
        }
    }

    private fun accept(incoming: Incoming, add: (Incoming) -> Unit) {
        if (incoming.isEmpty) return
        add(incoming)
        val added = listOfNotNull(
            incoming.images.size.takeIf { it > 0 }?.plural("image"),
            incoming.cards.size.takeIf { it > 0 }?.plural("card"),
        )
        status =
            when {
                added.isEmpty() -> incoming.failures.joinToString("; ")
                incoming.failures.isEmpty() -> "Added ${added.joinToString(" and ")}"
                else -> "Added ${added.joinToString(" and ")}. Skipped: ${incoming.failures.joinToString("; ")}"
            }
    }
}
