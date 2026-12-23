package com.isycat.cardstudio.generator

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEvent
import com.isycat.cardstudio.kit.io.LocalFile

/**
 * A card generator: a tab of its own in a cardSTUDIO shell, beside the others on the rail. The desktop app loads one
 * through its plugin, where it's a microapp; the web app has its generators compiled in. A shell asks the same of each.
 */
@Suppress("TooManyFunctions") // everything a shell asks of a generator; most functions have a default
interface Generator {
    /** Unique and stable, like a package name: `com.isycat.cardstudio.ptcg`. */
    val id: String

    /** The tab's label, short enough to sit under its icon on the rail. */
    val title: String

    /** The tab's icon, about 24dp. */
    @Composable
    fun Icon()

    /** The same icon as a vector, for places that draw one (the window's tabs); null shows a generic plugin icon. */
    val tabIcon: ImageVector? get() = null

    /** The screen, shown beside the rail while the tab is selected. [host] is what the shell lets it see and do. */
    @Composable
    fun Content(host: GeneratorHost)

    /** A key pressed while the tab is selected and no field took it, offered before the shell's own shortcuts. True keeps it. */
    fun onKeyEvent(event: KeyEvent): Boolean = false

    /** The shell menu's file items while the tab is selected, in place of the shell's own. */
    val menuItems: List<GeneratorMenuItem> get() = emptyList()

    /** What the shell's Undo and Redo take back while the tab is selected; null leaves them the shell's. */
    val history: GeneratorHistory? get() = null

    /**
     * True while the tab has work that closing would lose, so the shell asks to save it first. With [documents], the
     * shell asks about each unsaved one instead, so this only counts where none is unsaved.
     */
    val hasUnsavedChanges: Boolean get() = false

    /**
     * What the tab has open, for a tab with one document at a time: like a card file's name without its extension (or
     * "Untitled"). Null when nothing is open. [documents] is made of it unless the generator has its own.
     */
    val documentName: String? get() = null

    /** Saves the unsaved work, when the user picks Save on closing. False if it wasn't saved (cancelled or failed). */
    suspend fun saveChanges(): Boolean = true

    /**
     * The documents the tab has open, in order, for the shell to name each by (cardSTUDIO gives each a tab in its title
     * bar). Read as Compose state. By default it's the one [documentName] names, if any, unsaved while
     * [hasUnsavedChanges], which can't be closed from the shell.
     */
    val documents: List<GeneratorDocument>
        get() = listOfNotNull(
            documentName?.let { GeneratorDocument(GeneratorDocument.ONLY, it, unsaved = hasUnsavedChanges, closable = false) },
        )

    /** The id of the document the tab shows, one of [documents]; null with none open. By default, the first. */
    val frontDocument: String? get() = documents.firstOrNull()?.id

    /** Shows the document [id] in the tab, as picking it in the shell does. */
    fun showDocument(id: String) = Unit

    /**
     * Starts a new document and shows it, as picking the tab on the shell's new tab screen does: it then joins
     * [documents], in front. By default nothing is started, and the tab shows what it has.
     */
    fun newDocument() = Unit

    /**
     * Closes the document [id] without asking: the shell has offered to save its unsaved work first ([saveDocument]).
     * Once closed, it's gone from [documents].
     */
    fun closeDocument(id: String) = Unit

    /** Saves the document [id], when the user picks Save as it's closed. False if it wasn't saved. By default, [saveChanges]. */
    suspend fun saveDocument(id: String): Boolean = saveChanges()

    /**
     * Opens [card], a card's file text from a card link, as new unsaved work in the tab, asking about unsaved work first
     * (once the tab is shown, if it hasn't been yet). False, and nothing opened, when it isn't a card this tab can read.
     */
    fun openLink(card: String): Boolean = false

    /**
     * The extensions of the tab's own card files, without the dot (`ptcgcard`). The shell opens these files in the tab
     * ([openCardFile]), adds the cards in them to its sheet ([sheetCards]), and offers to open them on a double-click.
     */
    val cardFileExtensions: List<String> get() = emptyList()

    /**
     * Opens [file], one of the tab's own card files, for editing, as the tab's Open does: beside the cards open, or
     * brought to the front when it's open already. [host] is the one [Content] is given. False when the tab can't open
     * card files; a file it can't read is reported in the tab.
     */
    fun openCardFile(file: LocalFile, host: GeneratorHost): Boolean = false

    /**
     * The card in [file], one of the tab's own card files, drawn for the sheet as Send to sheet draws it: one card, or one
     * a face. Each layer's source is [file]. [host] is the one [Content] is given. Fails with the reason when the file
     * can't be read. Slow: it draws off the UI thread, and is called on it.
     */
    suspend fun sheetCards(file: LocalFile, host: GeneratorHost): List<GeneratorCard> = emptyList()
}

/**
 * One of the documents a [Generator] has open. [id] tells it from the others for as long as it's open; [name] names it,
 * like a card file's name without its extension; [unsaved] marks it; [closable] lets the shell close it
 * ([Generator.closeDocument]).
 */
class GeneratorDocument(val id: String, val name: String, val unsaved: Boolean = false, val closable: Boolean = true) {
    companion object {
        /** The id of the one document a generator names by [Generator.documentName]. */
        const val ONLY = "document"
    }
}

/** One of a generator's own items in the shell's menu. [shortcut] is only shown; the generator handles the keys itself. */
class GeneratorMenuItem(
    val label: String,
    val onClick: () -> Unit,
    val shortcut: String? = null,
    val icon: ImageVector? = null,
    val enabled: Boolean = true,
)

/** An undo history of a generator's own, which the shell's Undo and Redo follow while its tab is selected. */
interface GeneratorHistory {
    val canUndo: Boolean
    val canRedo: Boolean

    /**
     * How many steps undo would take back: it grows by one with each new step, which lets a shell with undo of its own
     * record a step for each. Read as Compose state. By default one while [canUndo].
     */
    val undoDepth: Int get() = if (canUndo) 1 else 0

    /** The name of the step undo would take back ("Change name"), as Undo shows it; null when it has none. Read as Compose state. */
    val undoName: String? get() = null

    fun undo()

    fun redo()
}

/**
 * What a shell offers a generator. Its values are Compose state where they change, so a screen that reads them is
 * redrawn when they do.
 */
interface GeneratorHost {
    /** Shows [message] in the status bar, as the shell's own messages are. */
    fun showStatus(message: String)

    /**
     * A folder of the generator's own for its settings and files, made when first asked for: the desktop app's
     * `~/.cardstudio/plugins/<id>`. Null in the browser, which has no folders.
     */
    val configDir: LocalFile?

    /** The open project's sheet, to send cards to; null in a shell without one (the web app). */
    val sheet: CardSheet?

    /**
     * Writes [card] as a `.cscard` file, the file cardSTUDIO's sheet opens, as the sheet's own Export card… does: in
     * every shell, sheet or none. Slow; call it off the UI thread.
     */
    fun writeCardFile(file: LocalFile, card: GeneratorCard)
}

/** The sheet of the project a shell has open: cards printed together, which a generator can add its cards to. */
interface CardSheet {
    /**
     * Adds [card] to the end of the sheet, as one step to undo, and shows the sheet. Its tags are matched to the
     * project's by name, or made.
     */
    suspend fun addCard(card: GeneratorCard)
}

/** A card a generator made, for the sheet: [name] names its file when it's exported. */
class GeneratorCard(val name: String, val layers: List<GeneratorLayer>)

/**
 * One of a [GeneratorCard]'s images at full print size (44.494 px a millimetre: a 63 x 88 mm card is 2803 x 3915 px), and its [tag]: "Color", "Overlay",
 * "White", "Depth" or a custom tag's name. [source] is where it came from, shown as the layer's source.
 */
class GeneratorLayer(val tag: String, val image: ImageBitmap, val source: String? = null)
