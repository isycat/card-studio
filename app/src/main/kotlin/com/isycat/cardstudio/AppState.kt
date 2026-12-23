package com.isycat.cardstudio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.isycat.cardstudio.core.Anchor
import com.isycat.cardstudio.core.AppliedSettings
import com.isycat.cardstudio.core.Arithmetic
import com.isycat.cardstudio.core.CardSize
import com.isycat.cardstudio.core.Fill
import com.isycat.cardstudio.core.ImageLoader
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerClassifier
import com.isycat.cardstudio.core.LayerExporter
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.LayerSettings
import com.isycat.cardstudio.core.LayerTag
import com.isycat.cardstudio.core.Layout
import com.isycat.cardstudio.core.LayoutEngine
import com.isycat.cardstudio.core.PageFrame
import com.isycat.cardstudio.core.Print
import com.isycat.cardstudio.core.Processing
import com.isycat.cardstudio.core.SheetCard
import com.isycat.cardstudio.core.SheetLayer
import com.isycat.cardstudio.core.Spacing
import com.isycat.cardstudio.core.SpacingMode
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

// A sum still stands for its measure while it works out to the value within this, in mm.
private const val FORMULA_TOLERANCE = 1e-9

/**
 * One card on the sheet: its images, each tagged with the layer it prints on, and the size it's forced to print at, if
 * any. The images are in the order they stack: by their tags' order, and in their own order among images of one tag,
 * which the export merges bottom first.
 */
data class Card(val id: Long, val layers: List<CardLayer>, val forcedSize: CardSize? = null) {
    /** The card's images tagged [tag], bottom first. */
    fun layers(tag: LayerTag): List<CardLayer> = layers.filter { it.tag == tag }

    fun has(tag: LayerTag): Boolean = layers.any { it.tag == tag }

    /** The card's own size: its largest image's. Null with no images. */
    val natural: CardSize? get() = CardSize.slot(layers.map { it.size })

    /** The size the card prints at: [forcedSize] when there is one, otherwise [natural]. */
    val size: CardSize? get() = forcedSize ?: natural

    /** The card as the sheet draws it, its images scaled from [natural] to [size]. */
    val sheetCard: SheetCard? get() = natural?.let { SheetCard(forcedSize ?: it, it) }
}

/**
 * An image, the layer it prints on and how it's processed. [tagSetByUser] is false while the tag is the one detected
 * from the image. [settings] are the image's own, which win over the project's for its tag (see [applied]).
 */
data class CardLayer(
    val image: LayerImage,
    val tag: LayerTag,
    val tagSetByUser: Boolean = false,
    val settings: LayerSettings = LayerSettings.NONE,
) {
    val size: CardSize get() = image.size

    /** The settings the image prints with: its own over [tagSettings], the project's for its tag, over the defaults. */
    fun applied(tagSettings: Map<LayerTag, LayerSettings>): AppliedSettings =
        (settings over (tagSettings[tag] ?: LayerSettings.NONE)).applied(tag)

    /** What's done to the image as it prints, its depth measured against [tallestDepthMm] (see [AppliedSettings]). */
    fun processing(tagSettings: Map<LayerTag, LayerSettings>, tallestDepthMm: Double?): Processing =
        applied(tagSettings).processing(tag, tallestDepthMm)
}

/** A length in millimetres that can be typed as a sum, like `63.5+4`. [stepName] names a change to it for undo. */
enum class Measure(val stepName: String) {
    PAGE_WIDTH("Change page width"),
    PAGE_HEIGHT("Change page height"),
    SPACING_X("Change horizontal spacing"),
    SPACING_Y("Change vertical spacing"),
    FILL_MARGIN("Change fill margin"),
}

/** Everything a project file holds, taken at one moment so it can be written off the UI thread. */
data class Project(
    val frame: PageFrame,
    val spacing: Spacing,
    val anchor: Anchor,
    val customTags: List<LayerTag>,
    val cards: List<List<CardLayer>>,
    /** The sums measures were typed as; see [AppState.formula]. */
    val formulas: Map<Measure, String> = emptyMap(),
    /** The size each card (by index) is forced to print at, or null to print at its images' size. */
    val cardSizes: List<CardSize?> = emptyList(),
    val fill: Fill? = null,
    /** Every tag's name in stacking order, or empty for the default order (see [ProjectFile.layerOrder]). */
    val layerOrder: List<String> = emptyList(),
    /** How each tag's images are processed where a card's image doesn't say otherwise. */
    val tagSettings: Map<LayerTag, LayerSettings> = emptyMap(),
)

/** Everything an edit can change, as it was at [revision]: what undo and redo bring back. */
private data class Snapshot(
    val revision: Long,
    val cards: List<Card>,
    val customTags: List<LayerTag>,
    val frame: PageFrame,
    val spacing: Spacing,
    val anchor: Anchor,
    val formulas: Map<Measure, String>,
    val fill: Fill?,
    val layerOrder: List<String>,
    val tagSettings: Map<LayerTag, LayerSettings>,
) {
    fun sameAs(other: Snapshot) = copy(revision = other.revision) == other

    /** This snapshot with the images in [replaced] swapped for their replacements. */
    fun withImages(replaced: Map<LayerImage, LayerImage>) = if (replaced.isEmpty()) {
        this
    } else {
        copy(cards = cards.map { card -> card.copy(layers = card.layers.map { l -> replaced[l.image]?.let { l.copy(image = it) } ?: l }) })
    }
}

/**
 * The last thing worth telling the user ([text]): errors, export results. The status bar shows it for a while, then
 * fades it. The projects open together share one, so it says what happened whichever of them is in front.
 */
class StatusLine {
    var text by mutableStateOf<String?>(null)
        private set

    /** Counts [text] being set, so saying the same thing twice shows it afresh. */
    var count by mutableIntStateOf(0)
        private set

    fun show(message: String?) {
        text = message
        count++
    }
}

/**
 * One project open on the sheet: its cards, its settings, its file and its undo history. [statusLine] is the status bar's,
 * shared with the other projects open.
 */
@Suppress("TooManyFunctions") // One holder for the sheet's state and its edits, mirrored by the UI.
class AppState(
    private val reloadLayer: (LayerImage) -> LayerImage = ImageLoader::reload,
    private val classify: (BufferedImage) -> LayerTag = LayerClassifier::classify,
    private val now: () -> Long = System::currentTimeMillis,
    val statusLine: StatusLine = StatusLine(),
) {
    /** A new, empty project to open beside this one: read and classified the same way, sharing its status line. */
    fun another(): AppState = AppState(reloadLayer, classify, now, statusLine)

    // Every edit can be undone: cards and layers added, removed, moved or retagged, and every setting.
    private val history = History<Snapshot>(now = now)

    /** Called after an edit made a new undo entry, and after the entries were all dropped ([onHistoryCleared]). */
    var onHistoryRecorded: (name: String) -> Unit
        get() = history.onRecorded
        set(value) {
            history.onRecorded = value
        }

    var onHistoryCleared: () -> Unit
        get() = history.onCleared
        set(value) {
            history.onCleared = value
        }

    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    /** The name of the step undo would take back, as Undo shows it; null with nothing to undo. */
    val undoName: String? get() = history.undoName

    /** The name of the step redo would put back; null with nothing to redo. */
    val redoName: String? get() = history.redoName

    var cards by mutableStateOf(listOf<Card>())
        private set
    var selected by mutableStateOf(setOf<Long>())
        private set

    /** Tags the user made (or that were made for a second image of one tag), after the built-in ones. */
    var customTags by mutableStateOf(listOf<LayerTag>())
        private set

    private var frameState by mutableStateOf(PageFrame.DEFAULT)
    var frame: PageFrame
        get() = frameState
        set(value) {
            if (value != frameState) edit("Change page") { frameState = value }
        }

    private var spacingState by mutableStateOf(Spacing.DEFAULT)
    var spacing: Spacing
        get() = spacingState
        set(value) {
            if (value != spacingState) edit("Change spacing") { spacingState = value }
        }

    private var anchorState by mutableStateOf(Anchor.DEFAULT)

    /** Where the block of cards sits on the page. */
    var anchor: Anchor
        get() = anchorState
        set(value) {
            if (value != anchorState) edit("Change alignment") { anchorState = value }
        }

    private var formulaState by mutableStateOf(mapOf<Measure, String>())

    private var fillState by mutableStateOf<Fill?>(null)

    /** Whether, and how far, card edges are stretched into the gaps between and around them; null for no fill. */
    var fill: Fill?
        get() = fillState
        set(value) {
            if (value != fillState) edit("Change fill") { fillState = value }
        }

    /** The file this project was last opened from or saved to; null until it's saved. */
    var projectFile by mutableStateOf<File?>(null)
        private set

    // Every edit gives the project a new revision, and undo and redo take theirs back with them; the project is dirty
    // while it's at another revision than the one last saved.
    private var revision by mutableLongStateOf(0L)
    private var savedRevision by mutableLongStateOf(0L)
    private var revisions = 0L
    val dirty: Boolean get() = revision != savedRevision
    val currentRevision: Long get() = revision

    /** Marks the project as having changes its file lacks, as work recovered after a crash has. */
    fun markUnsaved() {
        revision = ++revisions
    }

    val projectName: String get() = projectFile?.nameWithoutExtension ?: "Untitled"

    /**
     * Whether nothing has been done to the project since it was started: no file, no cards, nothing to save and nothing
     * to undo or redo. Opening a project in its place loses nothing.
     */
    val untouched: Boolean get() = projectFile == null && cards.isEmpty() && !dirty && !canUndo && !canRedo

    /** Last thing worth telling the user, on the [statusLine]. */
    var status: String?
        get() = statusLine.text
        set(value) = statusLine.show(value)

    /** Counts [status] being set, so saying the same thing twice shows it afresh. */
    val statusCount: Int get() = statusLine.count

    private var nextId = 1L

    // Tag names in stacking order; empty while that's the default (LayerTag.defaultOrder).
    private var orderState by mutableStateOf(listOf<String>())

    /**
     * Every tag in the order layers stack in the preview and export, bottom first: the order the layer chips are
     * dragged into, or by default white, colour and overlay, then custom ones in the order they were made, then depth.
     */
    val tags: List<LayerTag> get() = ordered(LayerTag.defaultOrder(customTags), orderState)

    /**
     * How each tag's images are processed across the project, where a card's image doesn't say otherwise. Tags with no
     * settings of their own aren't in it.
     */
    var tagSettings by mutableStateOf(mapOf<LayerTag, LayerSettings>())
        private set

    /** Tags at least one card has, in tag order. Each is exported as one PNG (per page). */
    val usedTags: List<LayerTag> get() = tags.filter { tag -> cards.any { it.has(tag) } }

    /** The tallest any depth map stands, which white in the exported depth sheet stands for; null with none. */
    val tallestDepthMm: Double?
        get() = cards.flatMap { it.layers(LayerTag.DEPTH) }.maxOfOrNull { applied(it).depthMm }

    /** Distinct sizes the cards print at. When there's more than one, smaller cards are centred in [slot]. */
    val distinctSizes: List<CardSize> get() = cards.mapNotNull { it.size }.distinct()

    /** The space every card gets on the sheet: the widest and tallest image. Null until there's a card. */
    val slot: CardSize? get() = CardSize.slot(distinctSizes)

    /** The size spacing is measured against: the [slot], or a standard card before any are added. */
    val spacingBasis: CardSize get() = slot ?: CardSize.REFERENCE

    val layout: Layout?
        get() = slot?.let { LayoutEngine.layout(cards.size, it, frame, spacing, anchor) }

    val project: Project
        get() = Project(
            frame, spacing, anchor, customTags,
            cards.map {
                it.layers
            },
            formulas, cards.map { it.forcedSize }, fill, orderState, tagSettings,
        )

    /** The sums that still stand, by measure. */
    val formulas: Map<Measure, String> get() = Measure.entries.mapNotNull { m -> formula(m)?.let { m to it } }.toMap()

    /** What [measure] is now, in mm. */
    fun mm(measure: Measure): Double = when (measure) {
        Measure.PAGE_WIDTH -> frame.widthMm
        Measure.PAGE_HEIGHT -> frame.heightMm
        Measure.SPACING_X -> spacing.xMm
        Measure.SPACING_Y -> spacing.yMm
        Measure.FILL_MARGIN -> (fill ?: Fill()).marginMm
    }

    /**
     * The sum [measure] was typed as (`63.5+4`), kept so its parts can be changed later. Null when it's a plain number,
     * or when something else (a mode switch, a preset page) has changed the value since.
     */
    fun formula(measure: Measure): String? =
        formulaState[measure]?.takeIf { formula -> Arithmetic.evaluate(formula)?.let { abs(it - mm(measure)) < FORMULA_TOLERANCE } == true }

    /** Sets [measure] to [mm], typed as [formula], or as a plain number when that's null. */
    fun setMm(measure: Measure, mm: Double, formula: String? = null) {
        if (mm == mm(measure) && formula == formula(measure)) return
        // Typed a keystroke at a time, so the keystrokes in one field are undone together.
        edit(measure.stepName, key = measure) {
            when (measure) {
                Measure.PAGE_WIDTH -> frameState = frameState.copy(widthMm = mm)
                Measure.PAGE_HEIGHT -> frameState = frameState.copy(heightMm = mm)
                Measure.SPACING_X -> spacingState = spacingState.copy(xMm = mm)
                Measure.SPACING_Y -> spacingState = spacingState.copy(yMm = mm)
                Measure.FILL_MARGIN -> fillState = Fill(mm)
            }
            formulaState = if (formula == null) formulaState - measure else formulaState + (measure to formula)
        }
    }

    /** Turns the page between portrait and landscape, taking the width and height sums along. */
    fun rotatePage() {
        val width = formula(Measure.PAGE_WIDTH)
        val height = formula(Measure.PAGE_HEIGHT)
        edit("Rotate page") {
            frameState = frameState.rotated()
            formulaState = formulaState - Measure.PAGE_WIDTH - Measure.PAGE_HEIGHT +
                listOfNotNull(height?.let { Measure.PAGE_WIDTH to it }, width?.let { Measure.PAGE_HEIGHT to it })
        }
    }

    /** The settings [layer] prints with: its own, then the project's for its tag, then the defaults. */
    fun applied(layer: CardLayer): AppliedSettings = layer.applied(tagSettings)

    /** The settings [tag]'s images print with where they don't have their own: the project's, then the defaults. */
    fun applied(tag: LayerTag): AppliedSettings = settingsFor(tag).applied(tag)

    /** The project's own settings for [tag], which its images follow where they don't have their own. */
    fun settingsFor(tag: LayerTag): LayerSettings = tagSettings[tag] ?: LayerSettings.NONE

    /** How many cards have an image tagged [tag]. */
    fun usage(tag: LayerTag): Int = cards.count { it.has(tag) }

    /** Starts an empty, unsaved project on [frame] with [spacing] and [anchor]. */
    fun newProject(frame: PageFrame = this.frame, spacing: Spacing = this.spacing, anchor: Anchor = this.anchor) {
        open(Project(frame, spacing, anchor, emptyList(), emptyList()), file = null)
    }

    /** Switches what the spacing values measure, converting them so the cards stay where they are. */
    fun setSpacingMode(mode: SpacingMode) {
        val converted = spacing.convertedTo(mode, spacingBasis)
        if (converted != spacingState) edit("Change spacing mode") { spacingState = converted }
    }

    /** Replaces everything with [project], read from [file]. */
    fun open(project: Project, file: File?) {
        frameState = project.frame
        spacingState = project.spacing
        anchorState = project.anchor
        formulaState = project.formulas
        customTags = project.customTags
        orderState = project.layerOrder
        tagSettings = project.tagSettings.filterValues { !it.isEmpty }
        cards = project.cards.mapIndexed { i, layers -> Card(nextId++, stacked(layers), project.cardSizes.getOrNull(i)) }
        fillState = project.fill
        selected = emptySet()
        projectFile = file
        revision = ++revisions
        savedRevision = revision
        history.clear()
    }

    /**
     * Records that the project as it was at [atRevision] is now in [file]. [replaced] maps pasted images to the
     * files they were written to, so those layers can be reloaded from now on.
     */
    fun saved(file: File, atRevision: Long, replaced: Map<LayerImage, LayerImage> = emptyMap()) {
        if (replaced.isNotEmpty()) {
            cards = snapshot().withImages(replaced).cards
            history.rewrite { it.withImages(replaced) }
        }
        projectFile = file
        savedRevision = atRevision
    }

    /** Takes back the last edit (or step of edits); the selection keeps whichever selected cards are still there. */
    fun undo() {
        history.undo(snapshot())?.let(::restore)
    }

    /** Puts back the edit undo last took back. */
    fun redo() {
        history.redo(snapshot())?.let(::restore)
    }

    /**
     * Makes the edits until [endStep] one step for undo: a card dragged through the list moves past each card on the
     * way, but it was one drag.
     */
    fun beginStep(name: String? = null) = history.beginStep(name)

    fun endStep() = history.endStep()

    /** Runs [edits] as one step for undo, named [name] (or by its first edit when null). */
    fun <T> step(name: String? = null, edits: () -> T): T {
        beginStep(name)
        try {
            return edits()
        } finally {
            endStep()
        }
    }

    fun addCards(images: List<LayerImage>) = edit(if (images.size == 1) "Add card" else "Add cards") {
        cards = cards + images.map { Card(nextId++, listOf(CardLayer(it, classify(it.image)))) }
    }

    /**
     * Adds [image] to a card under [tag] (matched to this project's tags by name), or the tag detected for it, on top of
     * any images the card has with that tag: several images of one tag are merged, bottom first.
     */
    fun addLayer(
        cardId: Long,
        image: LayerImage,
        tag: LayerTag? = null,
        tagSetByUser: Boolean = false,
        settings: LayerSettings = LayerSettings.NONE,
    ) = updateCard(cardId, "Add image") { card ->
        val wanted = tag?.let(::ownTag) ?: classify(image.image)
        card.copy(layers = stacked(card.layers + CardLayer(image, wanted, tagSetByUser, settings)))
    }

    /**
     * Tags a card's image with [tag]. It moves to stack with that tag's images, above the ones that were before it in
     * the card and below the rest.
     */
    fun setTag(cardId: Long, layerIndex: Int, tag: LayerTag) = updateCard(cardId, "Tag image as ${tag.name}") { card ->
        if (layerIndex !in card.layers.indices) return@updateCard card
        card.copy(
            layers = stacked(
                card.layers.mapIndexed { i, layer ->
                    if (i ==
                        layerIndex
                    ) {
                        layer.copy(tag = tag, tagSetByUser = true)
                    } else {
                        layer
                    }
                },
            ),
        )
    }

    /**
     * Changes how a card's image is processed. Typed a keystroke at a time, so changes to one image's settings made one
     * after another are undone together.
     */
    fun setLayerSettings(cardId: Long, layerIndex: Int, settings: LayerSettings) {
        val layer = cards.firstOrNull { it.id == cardId }?.layers?.getOrNull(layerIndex) ?: return
        if (layer.settings == settings) return
        edit("Change image settings", key = Triple("layer", cardId, layerIndex)) {
            cards = cards.map { card ->
                if (card.id !=
                    cardId
                ) {
                    card
                } else {
                    card.copy(
                        layers = card.layers.mapIndexed { i, l ->
                            if (i ==
                                layerIndex
                            ) {
                                l.copy(settings = settings)
                            } else {
                                l
                            }
                        },
                    )
                }
            }
        }
    }

    /**
     * Changes how [tag]'s images are processed on every card, where an image doesn't say otherwise. Typed a keystroke at
     * a time, like [setLayerSettings].
     */
    fun setTagSettings(tag: LayerTag, settings: LayerSettings) {
        if (settingsFor(tag) == settings) return
        edit("Change ${tag.name} settings", key = "tag-settings" to tag) {
            tagSettings = if (settings.isEmpty) tagSettings - tag else tagSettings + (tag to settings)
        }
    }

    /**
     * Moves [tag] to where [target] is in the stacking order, the tags between shifting along, as dragging the layer
     * chips does. Every card's images are restacked to match.
     */
    fun moveTag(tag: LayerTag, target: LayerTag) {
        val current = tags
        val from = current.indexOf(tag)
        val to = current.indexOf(target)
        if (from < 0 || to < 0 || from == to) return
        val names = current.moved(from, to).map { it.name }
        val default = LayerTag.defaultOrder(customTags).map { it.name }
        edit("Reorder tags") {
            orderState = if (names == default) emptyList() else names
            cards = cards.map { it.copy(layers = stacked(it.layers)) }
        }
    }

    /** Makes a custom tag called [name], or returns the existing tag of that name. Null when the name is blank. */
    fun createTag(name: String): LayerTag? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        tags.firstOrNull { it.sameAs(trimmed) }?.let { return it }
        val tag = LayerTag(trimmed)
        edit("Create tag $trimmed") {
            customTags = customTags + tag
            // In an order of the user's own, a new tag still goes under the depth map, as it would by default.
            val depth = orderState.indexOfFirst { LayerTag.DEPTH.sameAs(it) }
            if (depth >= 0) orderState = orderState.take(depth) + tag.name + orderState.drop(depth)
        }
        return tag
    }

    /** Renames a custom tag everywhere it's used. Returns false (and says why in [status]) when it can't. */
    fun renameTag(tag: LayerTag, name: String): Boolean {
        val trimmed = name.trim()
        val problem =
            when {
                tag.isBuiltIn -> "${tag.name} is built in and can't be renamed"
                trimmed.isEmpty() -> "A tag needs a name"
                tags.any { it != tag && it.sameAs(trimmed) } -> "There's already a tag called $trimmed"
                else -> null
            }
        if (problem != null) {
            status = problem
            return false
        }
        if (trimmed == tag.name) return true
        val renamed = LayerTag(trimmed)
        edit("Rename tag") {
            customTags = customTags.map { if (it == tag) renamed else it }
            orderState = orderState.map { if (tag.sameAs(it)) renamed.name else it }
            tagSettings = tagSettings.mapKeys { (key, _) -> if (key == tag) renamed else key }
            cards = cards.map { card -> card.copy(layers = card.layers.map { if (it.tag == tag) it.copy(tag = renamed) else it }) }
        }
        return true
    }

    /** Deletes a custom tag no card uses. */
    fun deleteTag(tag: LayerTag) {
        if (tag.isBuiltIn || usage(tag) > 0) return
        edit("Delete tag ${tag.name}") {
            customTags = customTags - tag
            orderState = orderState.filterNot { tag.sameAs(it) }
            tagSettings = tagSettings - tag
        }
    }

    fun removeLayer(cardId: Long, layerIndex: Int) =
        updateCard(cardId, "Remove image") { card -> card.copy(layers = card.layers.filterIndexed { i, _ -> i != layerIndex }) }

    /**
     * Moves a card's image among the card's other images of its tag, which decides the order they're merged in. It
     * can't move past images of other tags: the tags' order decides that.
     */
    fun moveLayer(cardId: Long, layerIndex: Int, delta: Int) = updateCard(cardId, "Move image") { card ->
        val range = sameTagRange(card, layerIndex) ?: return@updateCard card
        card.copy(layers = card.layers.moved(layerIndex, (layerIndex + delta).coerceIn(range)))
    }

    /** The indices of the images in [card] that [layerIndex] can move between: those with its tag. */
    fun sameTagRange(card: Card, layerIndex: Int): IntRange? {
        val tag = card.layers.getOrNull(layerIndex)?.tag ?: return null
        return card.layers.indexOfFirst { it.tag == tag }..card.layers.indexOfLast { it.tag == tag }
    }

    fun moveCard(cardId: Long, delta: Int) {
        val index = cards.indexOfFirst { it.id == cardId }
        if (index >= 0) moveCardTo(index, index + delta)
    }

    /** Takes the card at [from] out and puts it back in at [to], shifting the cards in between. */
    fun moveCardTo(from: Int, to: Int) {
        if (from == to || from !in cards.indices || to !in cards.indices) return
        edit("Move card") { cards = cards.moved(from, to) }
    }

    /**
     * Prints the cards [ids] at [widthPx] × [heightPx] instead of their images' size. A side left null keeps each card's
     * proportions when [keepProportions] (following the side that was given), and otherwise stays as it is. Forcing a
     * card back to its own size clears the override.
     */
    fun resizeCards(ids: Set<Long>, widthPx: Int? = null, heightPx: Int? = null, keepProportions: Boolean = true) {
        val resized =
            cards.map { card ->
                val natural = card.natural
                val current = card.size
                if (card.id !in ids || natural == null || current == null) return@map card
                val width =
                    widthPx ?: if (keepProportions && heightPx != null) {
                        (heightPx.toDouble() * natural.widthPx / natural.heightPx).roundToInt()
                    } else {
                        current.widthPx
                    }
                val height =
                    heightPx ?: if (keepProportions && widthPx != null) {
                        (widthPx.toDouble() * natural.heightPx / natural.widthPx).roundToInt()
                    } else {
                        current.heightPx
                    }
                val size = CardSize(width.coerceAtLeast(1), height.coerceAtLeast(1))
                card.copy(forcedSize = size.takeIf { it != natural })
            }
        // Typed a keystroke at a time, like a measure.
        if (resized != cards) edit(if (ids.size == 1) "Resize card" else "Resize cards", key = "size" to ids) { cards = resized }
    }

    /** Lets the cards [ids] print at their images' own size again. */
    fun resetCardSize(ids: Set<Long>) {
        if (cards.none { it.id in ids && it.forcedSize != null }) return
        edit("Reset card size") { cards = cards.map { if (it.id in ids) it.copy(forcedSize = null) else it } }
    }

    fun duplicateCard(cardId: Long) {
        val index = cards.indexOfFirst { it.id == cardId }
        if (index < 0) return
        edit("Duplicate card") { cards = cards.toMutableList().apply { add(index + 1, cards[index].copy(id = nextId++)) } }
    }

    /**
     * Adds copies of [copied] (cards copied with Ctrl+C, perhaps in another project) after the last selected card, or at
     * the end, and selects them. Their tags are matched to this project's by name, and any it lacks are made.
     */
    fun pasteCards(copied: List<Card>) {
        if (copied.isEmpty()) return
        edit(if (copied.size == 1) "Paste card" else "Paste cards") {
            val pasted = copiesOf(copied)
            val at = cards.indexOfLast { it.id in selected }.let { if (it < 0) cards.size else it + 1 }
            cards = cards.toMutableList().apply { addAll(at, pasted) }
            selected = pasted.map { it.id }.toSet()
        }
    }

    /** Adds [imported] (cards read from card files) at the end, their tags matched to this project's like [pasteCards]. */
    fun importCards(imported: List<Card>) {
        if (imported.isEmpty()) return
        edit(if (imported.size == 1) "Add card" else "Add cards") { cards = cards + copiesOf(imported) }
    }

    private fun copiesOf(cards: List<Card>): List<Card> =
        cards.map { card -> card.copy(id = nextId++, layers = stacked(card.layers.map { it.copy(tag = ownTag(it.tag)) })) }

    /** This project's tag of [tag]'s name, which is made (as a custom tag) if the project doesn't have one. */
    private fun ownTag(tag: LayerTag): LayerTag = tags.firstOrNull { it.sameAs(tag.name) } ?: tag.also { customTags = customTags + it }

    fun removeCards(ids: Set<Long>) {
        if (cards.none { it.id in ids }) return
        edit(if (cards.count { it.id in ids } == 1) "Remove card" else "Remove cards") { cards = cards.filterNot { it.id in ids } }
        selected = selected - ids
    }

    fun toggleSelected(cardId: Long) {
        selected = if (cardId in selected) selected - cardId else selected + cardId
    }

    /** Selects [cardId] alone. */
    fun selectOnly(cardId: Long) {
        if (cards.any { it.id == cardId }) selected = setOf(cardId)
    }

    fun selectAll() {
        selected = cards.map { it.id }.toSet()
    }

    fun clearSelection() {
        selected = emptySet()
    }

    /**
     * Re-reads every card's images: see [reload]. [redrawn] holds the cards drawn again from the card files a plugin
     * draws ([com.isycat.cardstudio.ui.Actions] draws them first), by file, or why one couldn't be.
     */
    fun reloadAll(redrawn: Map<File, Result<List<Card>>> = emptyMap()) = reload(cards.map { it.id }.toSet(), redrawn)

    fun reloadSelected(redrawn: Map<File, Result<List<Card>>> = emptyMap()) = reload(selected, redrawn)

    /**
     * Re-reads every image of [ids] from its file or web address, keeping its tag. Pasted images stay as they are. An
     * image from a card file a plugin draws is taken from that card as [redrawn] holds it.
     */
    fun reload(ids: Set<Long>, redrawn: Map<File, Result<List<Card>>> = emptyMap()) = reloadWhere(redrawn) { card, _ -> card.id in ids }

    /** Re-reads one image of one card from its file or web address, or from [redrawn]. */
    fun reloadImage(cardId: Long, layerIndex: Int, redrawn: Map<File, Result<List<Card>>> = emptyMap()) =
        reloadWhere(redrawn) { card, index -> card.id == cardId && index == layerIndex }

    /** The card files a plugin draws, as [isCardFile] tells them, that reloading [ids] (one layer of each, or all) reads. */
    fun cardFilesToReload(ids: Set<Long>, layerIndex: Int? = null, isCardFile: (File) -> Boolean): Set<File> = cards.filter { it.id in ids }
        .flatMap { card -> if (layerIndex == null) card.layers else listOfNotNull(card.layers.getOrNull(layerIndex)) }
        .mapNotNull { (it.image.source as? ImageSource.FromFile)?.file?.takeIf(isCardFile) }
        .toSet()

    // A reload isn't an edit to undo: the fresh pixels are carried into the history too, so undo never brings back
    // the stale ones.
    private fun reloadWhere(redrawn: Map<File, Result<List<Card>>>, wanted: (Card, layerIndex: Int) -> Boolean) {
        val failures = mutableListOf<String>()
        val replaced = mutableMapOf<LayerImage, LayerImage>()
        cards =
            cards.map { card ->
                card.copy(
                    layers =
                    card.layers.mapIndexed { index, layer ->
                        if (!wanted(card, index) || !layer.image.canReload) return@mapIndexed layer
                        val drawn = (layer.image.source as? ImageSource.FromFile)?.file?.let(redrawn::get)
                        runCatching { if (drawn != null) redrawnLayer(card, index, drawn.getOrThrow()) else reloadLayer(layer.image) }
                            .onSuccess { replaced[layer.image] = it }
                            .map { layer.copy(image = it) }
                            .getOrElse {
                                failures += "${layer.image.source.label}: ${it.message}"
                                layer
                            }
                    },
                )
            }
        history.rewrite { it.withImages(replaced) }
        val reloaded = replaced.size
        status =
            if (failures.isEmpty()) {
                "Reloaded $reloaded image${if (reloaded == 1) "" else "s"}"
            } else {
                "Couldn't reload ${failures.size}: ${failures.joinToString("; ")}"
            }
    }

    /**
     * The image that takes the place of [card]'s layer [index] from its card file drawn again ([faces], one card a face):
     * of the face most like [card] as it is, the layer with its tag, as many layers of that tag in as it is.
     */
    private fun redrawnLayer(card: Card, index: Int, faces: List<Card>): LayerImage {
        val layer = card.layers[index]
        val nth = card.layers.take(index).count { it.tag == layer.tag && it.image.source == layer.image.source }
        val face = faces.minByOrNull { face -> difference(face, card) } ?: error("it holds no card now")
        val match = face.layers(layer.tag).getOrNull(nth) ?: error("its card has no ${layer.tag.name} layer now")
        return LayerImage(layer.image.source, match.image.image, stored = null)
    }

    // How unlike [a] and [b] look: their first layers of each tag both have, compared at a small size.
    private fun difference(a: Card, b: Card): Double {
        val tags = a.layers.map { it.tag }.distinct().filter(b::has)
        if (tags.isEmpty()) return Double.MAX_VALUE
        return tags.sumOf { tag -> Thumbnails.difference(a.layers(tag).first().image.image, b.layers(tag).first().image.image) }
    }

    /**
     * Writes one PNG per tag in [only] (every used tag by default), each holding every card's images for that tag,
     * processed and merged bottom first.
     */
    fun export(dir: File, only: List<LayerTag> = usedTags, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): List<File> {
        val layout = exportLayout(only)
        return LayerExporter.export(layout, only.map { sheetLayer(it) }, dir, cards.map { it.sheetCard }, fill, onProgress)
    }

    /** The layout to export [tags] on, after checking the cards fit and none of their images are missing. */
    fun exportLayout(tags: List<LayerTag>): Layout {
        val layout = checkNotNull(layout) { "Add cards before exporting" }
        check(layout.fits) { layout.problem ?: "Cards don't fit on the page" }
        val missing = cards.flatMap { card -> card.layers.filter { it.tag in tags && it.image.missing } }
        check(missing.isEmpty()) {
            "${missing.size} image${if (missing.size == 1) " is" else "s are"} missing (${missing.joinToString {
                it.image.source.label
            }}); " +
                "reload or remove them first"
        }
        return layout
    }

    /** [tag]'s sheet: every card's images with it, bottom first, with their processing. */
    fun sheetLayer(tag: LayerTag): SheetLayer {
        val tallest = tallestDepthMm
        return SheetLayer(
            tag.fileName,
            cards.map { card -> card.layers(tag).map { Print(it.image.image, it.processing(tagSettings, tallest)) } },
        )
    }

    /** [layers] in stacking order: by their tags' order, keeping their own order among images of one tag. */
    private fun stacked(layers: List<CardLayer>): List<CardLayer> {
        val rank = tags.withIndex().associate { (i, tag) -> tag to i }
        return layers.sortedBy { rank[it.tag] ?: Int.MAX_VALUE }
    }

    /** [tags] in the order [names] gives, those it doesn't name after the rest in their own order. */
    private fun ordered(tags: List<LayerTag>, names: List<String>): List<LayerTag> {
        if (names.isEmpty()) return tags
        val rank = names.withIndex().associate { (i, name) -> name.lowercase() to i }
        return tags.sortedBy { rank[it.name.lowercase()] ?: Int.MAX_VALUE }
    }

    /**
     * Makes a change that undo can take back, as a new revision, named [name] where Undo and Redo show it. A change that
     * leaves everything as it was isn't one. Changes with the same [key] made one after another (keystrokes in one
     * field) are undone together.
     */
    private fun edit(name: String, key: Any? = null, change: () -> Unit) {
        val before = snapshot()
        change()
        if (snapshot().sameAs(before)) return
        history.record(before, name, key)
        revision = ++revisions
    }

    private fun snapshot() =
        Snapshot(revision, cards, customTags, frameState, spacingState, anchorState, formulaState, fillState, orderState, tagSettings)

    private fun restore(snapshot: Snapshot) {
        cards = snapshot.cards
        customTags = snapshot.customTags
        frameState = snapshot.frame
        spacingState = snapshot.spacing
        anchorState = snapshot.anchor
        formulaState = snapshot.formulas
        fillState = snapshot.fill
        orderState = snapshot.layerOrder
        tagSettings = snapshot.tagSettings
        revision = snapshot.revision
        val ids = cards.mapTo(mutableSetOf()) { it.id }
        selected = selected.filterTo(mutableSetOf()) { it in ids }
    }

    private fun updateCard(cardId: Long, name: String, transform: (Card) -> Card) = edit(name) {
        cards = cards.map { if (it.id == cardId) transform(it) else it }
    }

    private fun <T> List<T>.moved(from: Int, to: Int): List<T> {
        if (from !in indices || to !in indices) return this
        return toMutableList().apply { add(to, removeAt(from)) }
    }
}

/** Pictures compared at a small size, to tell which of several is most like another. */
internal object Thumbnails {
    private const val SIDE = 16
    private const val CHANNELS = 4
    private const val MASK = 0xFF
    private const val CHANNEL_BITS = 8

    /** The mean difference of [a] and [b]'s channels (alpha too), each drawn [SIDE] pixels square: 0 to 255. */
    fun difference(a: BufferedImage, b: BufferedImage): Double {
        val x = small(a)
        val y = small(b)
        var total = 0L
        for (i in x.indices) {
            for (shift in 0 until CHANNELS) {
                total +=
                    abs((x[i] ushr (shift * CHANNEL_BITS) and MASK) - (y[i] ushr (shift * CHANNEL_BITS) and MASK))
            }
        }
        return total.toDouble() / (x.size * CHANNELS)
    }

    private fun small(image: BufferedImage): IntArray {
        val thumb = BufferedImage(SIDE, SIDE, BufferedImage.TYPE_INT_ARGB)
        val g = thumb.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.drawImage(image, 0, 0, SIDE, SIDE, null)
        } finally {
            g.dispose()
        }
        return thumb.getRGB(0, 0, SIDE, SIDE, null, 0, SIDE)
    }
}
