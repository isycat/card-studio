package com.isycat.cardstudio.plugin

import androidx.compose.runtime.Composable
import java.awt.image.BufferedImage
import java.io.File

/**
 * A way to export the open project. The exporters with the highest [buttonPriority] get the export button: one alone
 * takes all of it, and those less than 1 below the highest share it, split side by side (highest first, then by
 * [label]). The rest are in the menu beside it. The app's own PNG export is [ButtonPriority.NORMAL], and the user can
 * change any exporter's priority in Settings.
 */
interface Exporter {
    /** Unique and stable, like a package name: `com.example.eufymake`. */
    val id: String

    /** What its button or menu item says: "Export to eufyMake". */
    val label: String

    /** Its icon, about 24dp, beside [label]. */
    @Composable
    fun Icon()

    /** How strongly it wants the export button; see [Exporter]. */
    val buttonPriority: Double get() = ButtonPriority.NORMAL

    /**
     * Exports the project, off the UI thread, when it's clicked. The export buttons are disabled and say "Exporting…"
     * until it returns; anything it throws is shown in the status bar.
     */
    suspend fun export(host: ExportHost)
}

/** Usual [Exporter.buttonPriority] values. */
object ButtonPriority {
    /** In the menu, unless nothing else is on the button. */
    const val LOW = -100.0

    /** The app's PNG export; an exporter at this priority shares the button with it. */
    const val NORMAL = 0.0

    /** Takes the button from the app's PNG export. */
    const val HIGH = 100.0
}

/** What cardSTUDIO gives an [Exporter]: the project laid out on its pages, and ways to ask, report and open. */
interface ExportHost {
    /** The open project's name: its file's, or "Untitled" before it's saved. */
    val projectName: String

    /** The open project's file, or null before it's saved. */
    val projectFile: File?

    /** Image pixels per millimetre: 4000 px is 89.9 mm. */
    val pxPerMm: Double

    /** Every tag the cards use, in the project's layer order: the bottom of the stack first. */
    val tags: List<ExportTag>

    /** The pages, each with a full-page image per tag and its cards where they print on it. */
    val pages: List<ExportPage>

    /** A folder of the exporter's own for its settings (`~/.cardstudio/plugins/<id>`), made when first asked for. */
    val configDir: File

    /**
     * Shows [content] in a dialog in the app's style (a surface with its padding and shape: put a title, the fields and
     * the buttons in it), and waits for it to close. [content] closes it by calling its argument with a result, or
     * null to cancel; so does clicking outside it or Escape, with null.
     */
    suspend fun <T : Any> dialog(content: @Composable (close: (T?) -> Unit) -> Unit): T?

    /** Asks where to save, with the platform's dialog, suggesting [fileName]. Null when cancelled. */
    suspend fun pickSaveFile(title: String, fileName: String, typeName: String, extension: String): File?

    /** Shows how far the export has got, from 0 to 1, in the status bar. */
    fun progress(fraction: Float)

    /** Shows [message] in the status bar, as the app's own messages are. */
    fun showStatus(message: String)

    /** Opens [file] with the program the system opens it with, as a double-click would. */
    fun open(file: File)
}

/** A tag, the layer it makes: [kind] says which built-in tag it is, if it is one. */
class ExportTag(val name: String, val kind: Kind) {
    enum class Kind { COLOR, OVERLAY, WHITE, DEPTH, CUSTOM }
}

/**
 * One printed page, [number] counting from 1: a full-page image per tag in [sheets] (what the app's PNG export
 * writes), or each card on its own in [cards].
 */
class ExportPage(val number: Int, val widthMm: Double, val heightMm: Double, val sheets: List<ExportSheet>, val cards: List<ExportCard>)

/**
 * One tag's image of a whole page: every card's images for [tag] where they print, processed (opacity, dithering) and
 * merged bottom first, with any fill. [image] renders it at full print size; each call renders it again, and a page is
 * hundreds of megabytes, so render one at a time.
 */
class ExportSheet(
    val tag: ExportTag,
    /**
     * For the Depth tag, the height white stands for: the tallest of the project's depth maps. Lower ones are drawn
     * darker in proportion, so the sheet's greys are heights from 0 to this. Null for other tags.
     */
    val depthMm: Double? = null,
    private val render: () -> BufferedImage,
) {
    fun image(): BufferedImage = render()
}

/**
 * A card where it prints on its page: [xMm] and [yMm] from the page's top left, and its size. With Fill on, these
 * include the card's bleed, which its images have too.
 */
class ExportCard(
    val name: String,
    val xMm: Double,
    val yMm: Double,
    val widthMm: Double,
    val heightMm: Double,
    /**
     * In the project's layer order, the bottom of the stack first. Several can share a tag: they're merged in this
     * order, as the sheets merge them.
     */
    val layers: List<ExportLayer>,
)

/**
 * One of a card's images, for one [tag]. [source] is where it came from (a file's path or a web address), when known.
 * [image] renders it at full print size, the card's size with any bleed, with its opacity and dithering; each call
 * renders it again, so keep only what you need.
 */
class ExportLayer(
    val tag: ExportTag,
    val source: String?,
    /** For a depth map, the height its white stands for; its greys aren't scaled to other depth maps'. */
    val depthMm: Double? = null,
    private val render: () -> BufferedImage,
) {
    fun image(): BufferedImage = render()
}
