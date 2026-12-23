package com.isycat.cardstudio.plugin

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEvent
import java.io.File

/** The plugin API's version. A plugin built against a newer one than the app's is refused rather than half working. */
object PluginApi {
    /**
     * 2 added [Exporter]s, cards sent to the sheet, and microapp keys, menus, undo and unsaved changes. 3 added
     * [MicroApp.documentName], naming what a tab has open (since 2026-11-02 as its own tab in the title bar). 4 added
     * [MicroApp.documents]: several documents open in a tab, each a title bar tab of its own that can be closed. 5 added
     * [MicroApp.fileTypes]: a tab's own card files, which the app opens in the tab, adds to the sheet, and offers to open
     * on a double-click.
     */
    const val VERSION = 5

    /** A plugin's file extension: a plain jar, named `<name>.csplugin`. */
    const val EXTENSION = "csplugin"

    /** What plugin files were called before 2026-10-23; they still load, unless the same plugin is there as a [EXTENSION]. */
    const val OLD_EXTENSION = "chplugin"

    /** Every extension a plugin loads from. */
    val EXTENSIONS = listOf(EXTENSION, OLD_EXTENSION)
}

/**
 * A cardSTUDIO plugin: a jar named `.csplugin`, naming its [Plugin] class in
 * `META-INF/services/com.isycat.cardstudio.plugin.Plugin`. It's loaded on top of the app, so it uses the app's
 * Compose, Material 3 and icons rather than bundling its own, and it must be built with the same Kotlin and Compose
 * versions as the app.
 */
interface Plugin {
    /** The plugin's name, as the settings list shows it. */
    val name: String

    val version: String

    /** What the plugin adds to the rail: a tab for each. */
    val microApps: List<MicroApp> get() = emptyList()

    /** Ways to export the project the plugin adds, offered on and beside the export button. */
    val exporters: List<Exporter> get() = emptyList()

    /** The plugin API version this plugin was built against; leave it as it is. */
    val apiVersion: Int get() = PluginApi.VERSION
}

/**
 * A microapp: a screen of its own, opened from its tab on the rail. cardSTUDIO's sheet and settings are microapps too,
 * built in.
 */
interface MicroApp {
    /** Unique and stable, like a package name: `com.example.hello`. */
    val id: String

    /** The tab's label, short enough to sit under its icon on the rail. */
    val title: String

    /** The tab's icon, about 24dp. */
    @Composable
    fun Icon()

    /** The same icon as a vector, for places that draw one (the window's tabs); null shows a generic plugin icon. */
    val tabIcon: ImageVector? get() = null

    /** The screen, shown beside the rail while the tab is selected. [host] is what the app lets it see and do. */
    @Composable
    fun Content(host: MicroAppHost)

    /**
     * A key pressed while this tab is selected and no field took it, offered before the app's own shortcuts. Return
     * true to keep it. The sheet's shortcuts (by default Delete, Escape, M, Ctrl+A/C/X/V/E, zoom) only work on the
     * sheet's tab; new, open, save, undo, redo and the scroll keys (Ctrl+N/O/S, Ctrl+Z/Y/Shift+Z, Page Up/Down, Home,
     * End) work everywhere unless the tab keeps them. Users can change any of these keys in Settings.
     */
    fun onKeyEvent(event: KeyEvent): Boolean = false

    /**
     * The rail menu's file items while this tab is selected, in place of the project's New, Open, Save and Save as.
     * Empty keeps the project's.
     */
    val menuItems: List<MicroAppMenuItem> get() = emptyList()

    /** What Undo and Redo (the menu's and Ctrl+Z/Y) take back while this tab is selected; null leaves them the project's. */
    val history: UndoHistory? get() = null

    /**
     * True while the tab has work that closing the app would lose; the app asks to save it first. With [documents], the
     * app asks about each unsaved one instead, so this only counts where none is unsaved.
     */
    val hasUnsavedChanges: Boolean get() = false

    /**
     * What the tab has open, for a tab with one document at a time: like a card file's name without its extension (or
     * "Untitled" before it's saved). Null with nothing open. [documents] is made of it unless the tab has its own.
     */
    val documentName: String? get() = null

    /** Saves that work, when the user picks Save on closing. Returns false if it wasn't saved (cancelled or failed). */
    suspend fun saveChanges(): Boolean = true

    /**
     * The documents the tab has open, each with a tab of its own in the title bar, after the projects', in this order.
     * Picking one shows it ([showDocument]); its close button closes it ([closeDocument]). Read as Compose state, so a
     * change shows at once. By default it's the one [documentName] names, if any, unsaved while [hasUnsavedChanges], and
     * without a close button.
     */
    val documents: List<MicroAppDocument>
        get() = listOfNotNull(
            documentName?.let { MicroAppDocument(MicroAppDocument.ONLY, it, unsaved = hasUnsavedChanges, closable = false) },
        )

    /** The id of the document the tab shows, one of [documents]; null with none open. By default, the first. */
    val frontDocument: String? get() = documents.firstOrNull()?.id

    /** Shows the document [id] in the tab, as picking its title bar tab does (which selects this tab too). */
    fun showDocument(id: String) = Unit

    /**
     * Starts a new document in the tab and shows it, as picking the tab on the new tab screen does: it then joins
     * [documents], in front. By default nothing is started, and the tab shows what it has.
     */
    fun newDocument() = Unit

    /**
     * Closes the document [id], as its title bar tab's close button does, without asking: the app has offered to save
     * its unsaved changes first ([saveDocument]). Once closed, it's gone from [documents].
     */
    fun closeDocument(id: String) = Unit

    /**
     * Saves the document [id], when the user picks Save as it's closed, or as the app closes. Returns false if it wasn't
     * saved (cancelled or failed). By default, [saveChanges].
     */
    suspend fun saveDocument(id: String): Boolean = saveChanges()

    /**
     * The tab's own files (a card generator's cards): the app opens them in the tab ([openFile]) when they're opened
     * from the app or double-clicked, adds the cards in them to the sheet ([sheetCards]) when they're dropped on it or
     * picked for it, and offers to make Windows open them in cardSTUDIO.
     */
    val fileTypes: List<MicroAppFileType> get() = emptyList()

    /**
     * Opens [file], one of [fileTypes], in the tab, as its own Open does. The app then shows the tab. [host] is the one
     * [Content] is given. False when the tab doesn't open files; a file it can't read is reported in the tab.
     */
    fun openFile(file: File, host: MicroAppHost): Boolean = false

    /**
     * The card in [file], one of [fileTypes], drawn for the sheet as the tab sends it there: one card, or one a face.
     * Each layer's source is [file]. [host] is the one [Content] is given. Fails with the reason when the file can't be
     * read. Called on the UI thread; slow work runs off it.
     */
    suspend fun sheetCards(file: File, host: MicroAppHost): List<PluginCard> = emptyList()
}

/** One of a [MicroApp]'s own file types: files ending `.[extension]`, which Windows names [description] ("Pokemon card"). */
class MicroAppFileType(val extension: String, val description: String)

/**
 * One of the documents a [MicroApp] has open, with a tab of its own in the title bar. [id] tells it from the tab's other
 * documents for as long as it's open, whatever it's renamed to; [name] labels its tab, like a card file's name without its
 * extension; [unsaved] puts a dot on it; [closable] gives it a close button, which calls [MicroApp.closeDocument].
 */
class MicroAppDocument(val id: String, val name: String, val unsaved: Boolean = false, val closable: Boolean = true) {
    companion object {
        /** The id of the one document a tab names by [MicroApp.documentName]. */
        const val ONLY = "document"
    }
}

/** One of a microapp's own items in the rail menu. [shortcut] is only shown; the microapp handles the keys itself. */
class MicroAppMenuItem(
    val label: String,
    val onClick: () -> Unit,
    val shortcut: String? = null,
    val icon: ImageVector? = null,
    val enabled: Boolean = true,
)

/** An undo history of a microapp's own, which the rail menu's Undo and Redo and Ctrl+Z/Y follow while it's selected. */
interface UndoHistory {
    val canUndo: Boolean
    val canRedo: Boolean

    /** How many steps undo would take back: it grows by one with each new step. Read as Compose state. By default one while [canUndo]. */
    val undoDepth: Int get() = if (canUndo) 1 else 0

    /** The name of the step undo would take back ("Change name"), as Undo shows it; null when it has none. Read as Compose state. */
    val undoName: String? get() = null

    fun undo()

    fun redo()
}

/**
 * What cardSTUDIO offers a microapp. Its values are Compose state, so a screen that reads them is redrawn when they
 * change. Only the app implements it, so it gains members as the API grows.
 */
interface MicroAppHost {
    /** The open project's name: its file's, or "Untitled" before it's saved. */
    val projectName: String

    /** How many cards the open project has. */
    val cardCount: Int

    /** Shows [message] in the status bar, as the app's own messages are. */
    fun showStatus(message: String)

    /** A folder of the microapp's own for its settings and files (`~/.cardstudio/plugins/<id>`), made when first asked for. */
    val configDir: File

    /**
     * Adds [card] to the end of the sheet, as one step to undo, and switches to the sheet's tab to show it. Its tags are
     * matched to the project's by name, or made.
     */
    fun addCard(card: PluginCard)

    /** Writes [card] as a `.cscard` file, as a card's Export card… does, with its images inside. Slow; call it off the UI thread. */
    fun writeCardFile(file: File, card: PluginCard)
}
