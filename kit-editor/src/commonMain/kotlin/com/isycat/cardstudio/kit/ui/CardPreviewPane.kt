package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.generator.GeneratorMenuItem
import com.isycat.cardstudio.kit.card.CardHitMap
import com.isycat.cardstudio.kit.editor.CardActions
import com.isycat.cardstudio.kit.editor.CardDocument
import com.isycat.cardstudio.kit.editor.SceneBuilder
import com.isycat.compose.components.onMiddleDrag
import kotlin.math.pow

/** Test tag of the preview, used by screenshot tests. */
const val PREVIEW_TAG = "card-preview"

/** A part of the drawn card: its editor key and its bounds in card units. */
class PreviewPart(val key: String, val bounds: Rect)

/**
 * A rendered card as [CardPreviewPane] uses it. [size] is in card units. [cornerShare] is the corner radius as a share
 * of the width (0 when the card isn't clipped). [draw] draws the whole card, or only the parts on [draw]'s layer.
 *
 * A renderer that measures where its fields are printed gives their [hits], which the preview needs to edit fields on
 * the card ([OnCardEditing]), and [printedBox]: where a field or part is printed, which the outlines go round.
 */
interface PreviewScene {
    val size: Size
    val cornerShare: Float

    /** The fields' boxes, for editing them on the card; null when the renderer doesn't give them. */
    val hits: CardHitMap? get() = null

    fun partAt(at: Offset): PreviewPart?

    fun boundsOf(key: String): Rect?

    /** Where [key] is printed, which its outline goes round. By default its part's bounds. */
    fun printedBox(key: String): Rect? = boundsOf(key)

    fun draw(scope: DrawScope, layer: String?)

    /**
     * An id for each part [draw] draws, bottom first, so that in the browser each can be drawn a first time in a frame of
     * its own ([drawPart]). Empty when the renderer doesn't give them.
     */
    val drawings: List<String> get() = emptyList()

    /** Draws the part at [index] of [drawings] alone. */
    fun drawPart(scope: DrawScope, index: Int) = Unit
}

/** Reads and writes the [PicturePlace] of the card's picture at an index (picked as `art:<index>`). */
interface PicturePlaces<C> {
    fun placeOf(card: C, index: Int): PicturePlace?

    fun placed(card: C, index: Int, place: PicturePlace): C
}

/** The picture index in [picked] (`art:2` gives 2), or null if [picked] isn't a picture. */
fun pictureIndex(picked: String?): Int? = picked?.removePrefix("art:")?.takeIf { it != picked }?.toIntOrNull()

/** Moves picture [index] by [by] card units on a card of [cardSize]. One drag is one undo step. */
fun <C : Any> CardDocument<C>.movePicture(places: PicturePlaces<C>, index: Int, by: Offset, cardSize: Size) {
    edit(key = "art-move:$index") { card ->
        val place = places.placeOf(card, index) ?: return@edit card
        places.placed(card, index, place.copy(x = place.x + by.x / cardSize.width, y = place.y + by.y / cardSize.height))
    }
}

/** Scales picture [index] by [factor], clamped to [MIN_PICTURE_SCALE]..[MAX_PICTURE_SCALE]. */
fun <C : Any> CardDocument<C>.scalePicture(places: PicturePlaces<C>, index: Int, factor: Double) {
    edit(key = "art-scale:$index") { card ->
        val place = places.placeOf(card, index) ?: return@edit card
        places.placed(card, index, place.copy(scale = (place.scale * factor).coerceIn(MIN_PICTURE_SCALE, MAX_PICTURE_SCALE)))
    }
}

/**
 * Drags a picked part other than a picture. [start] gets the picked key and the drag's start in card units, and returns
 * a handler for the total travel so far in card units, or null to leave the drag to the pane.
 */
fun interface PartDrag {
    fun start(picked: String, at: Offset): ((travel: Offset) -> Unit)?
}

/**
 * The card editor's preview. Scroll zooms; middle-drag, or a drag that starts off the card, pans. Hovering a part
 * outlines it; clicking picks it and focuses its field. Dragging a picked picture moves it, and Alt+scroll resizes it.
 * Dropped pictures are added to the artwork; dropped card files are opened.
 *
 * - [scenes]: the scenes to show; [preview] adapts the newest one.
 * - [layers]: the print layers, bottom first, each shown or hidden from the layer menu.
 * - [menuItems]: the file menu.
 * - [opens]: the file types the start prompt lists over a fresh card.
 * - [exportScale]: export pixels per card unit for a card size; the zoom bar's 100%.
 * - [onKey]: handles a key before the pane's own keys.
 * - [onCard]: editing fields where they're printed, for a scene that gives its [PreviewScene.hits]. A field under the
 *   pointer then shows a hand and is outlined where it's printed, and a click opens its editor.
 * - [partDrag]: drags for picked parts other than pictures.
 * - [content]: overlays drawn over the card (hints, switches).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun <C : Any, S : Any> CardPreviewPane(
    document: CardDocument<C>,
    actions: CardActions<C>,
    view: PreviewView,
    scenes: SceneBuilder<*, S>,
    preview: (S) -> PreviewScene,
    pictures: PicturePlaces<C>,
    layers: List<String>,
    menuItems: List<GeneratorMenuItem>,
    opens: String,
    exportScale: (Size) -> Float,
    onFocus: (Boolean) -> Unit,
    onDeletePicked: () -> Boolean,
    modifier: Modifier = Modifier,
    onKey: (KeyEvent) -> Boolean = { false },
    onCard: OnCardEditing? = null,
    partDrag: PartDrag? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val built = scenes.scene
    val newest = remember(built) { built?.let(preview) }
    val firsts = rememberFirstDrawings(newest)
    val scene = firsts.of(newest)
    val colors = MaterialTheme.colorScheme
    var pointer by remember { mutableStateOf<Offset?>(null) }
    val current by rememberUpdatedState(scene)
    val editing by rememberUpdatedState(onCard)
    val drags by rememberUpdatedState(partDrag)
    val density = LocalDensity.current
    val focus = remember { FocusRequester() }
    view.marginPx = with(density) { 24.dp.toPx() }
    view.topReservePx = with(density) { 40.dp.toPx() }
    LaunchedEffect(newest?.size) {
        val size = newest?.size ?: return@LaunchedEffect
        view.card = size
        view.exportScale = exportScale(size)
    }
    val shown = document.shownLayers.within(layers)
    val hoverAt = pointer?.let(view::toCard)
    val hoveredPart = hoverAt?.let { scene?.partAt(it) }
    val hoveredField = hoverAt?.let { scene?.fieldAt(it, hoveredPart) }

    Box(
        modifier
            .testTag(PREVIEW_TAG)
            .clipToBounds()
            .background(PreviewBackground)
            .onSizeChanged { view.size = it }
            .onMiddleDrag(view::pan)
            .fileDropTarget(onDrop = actions::drop, onPaste = actions::paste)
            .focusRequester(focus)
            .onFocusChanged { onFocus(it.isFocused) }
            .focusable()
            .onKeyEvent { event -> event.type == KeyEventType.KeyDown && (onKey(event) || paneKey(event.key, document, onDeletePicked)) }
            .mouseHover { pointer = it?.takeUnless(document.onCard::holds) }
            // A field under the pointer is a click away from being edited.
            .pointerHoverIcon(if (hoveredField != null) PointerIcon.Hand else PointerIcon.Default)
            .onPointerEvent(PointerEventType.Scroll) { event ->
                val change = event.changes.first()
                // Wheel notches, not browser pixels.
                val steps = event.wheelNotches()
                val art = pictureIndex(document.picked)
                if (event.keyboardModifiers.isAltPressed && art != null) {
                    document.scalePicture(pictures, art, PICTURE_WHEEL_STEP.pow(-steps.toDouble()))
                } else {
                    view.zoom(PreviewView.WHEEL_STEP.pow(-steps), change.position)
                }
            }.pinchToZoom(view)
            .pointerInput(view) {
                // A click picks the part under it. A drag moves the picked picture, or pans if it starts elsewhere.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEvent.isPress) return@awaitEachGesture
                    // Presses on the editor on the card are the editor's.
                    if (document.onCard.holds(down.position)) return@awaitEachGesture
                    focus.requestFocus()
                    val at = view.toCard(down.position)
                    val part = current?.partAt(at)
                    val picked = document.picked
                    val pickedArt = pictureIndex(picked)
                    val onPickedArt = pickedArt != null && current?.boundsOf("art:$pickedArt")?.contains(at) == true
                    val ownDrag = if (onPickedArt || picked == null) null else drags?.start(picked, at)
                    var moved = false
                    drag(down.id) { change ->
                        val delta = change.position - change.previousPosition
                        if (!moved && (change.position - down.position).getDistance() < viewConfiguration.touchSlop) return@drag
                        moved = true
                        change.consume()
                        when {
                            onPickedArt -> current?.size?.let { document.movePicture(pictures, pickedArt, delta / view.scale, it) }
                            // Measured from the drag start so that slow drags don't lose sub-pixel steps.
                            ownDrag != null -> ownDrag((change.position - down.position) / view.scale)
                            else -> view.pan(delta)
                        }
                    }
                    if (!moved && !view.pinched) {
                        val field = current?.fieldAt(at, part)
                        val on = editing
                        when {
                            on != null && field != null && on.fields.edits(field.id) -> on.open(field.id, field.rect())
                            on != null -> on.close(part?.key)
                            else -> document.pick(part?.key)
                        }
                    }
                }
            },
    ) {
        firsts.hidden?.let { part ->
            Canvas(Modifier.fillMaxSize()) {
                withTransform({
                    translate(view.origin.x, view.origin.y)
                    scale(view.scale, view.scale, Offset.Zero)
                }) { part.draw(this) }
                drawRect(PreviewBackground)
            }
        }
        if (scene != null) {
            val selection = document.picked
            Canvas(Modifier.fillMaxSize()) {
                drawPreviewCard(scene.size, view, scene.cornerShare, colors.surfaceContainerHighest.takeIf { !shown.cardOnly }) {
                    if (shown.card) scene.draw(this, null)
                    shown.shownOf(layers).forEach { tag -> scene.draw(this, tag) }
                }
                val card = view.cardShape(scene.size, scene.cornerShare)
                // The field being edited is outlined where it's printed; otherwise whatever is picked.
                val edited = document.onCard
                val editedAt = edited.field?.let { f -> edited.box?.let { scene.printedBoxAt(f, it) } }
                val pickedBounds = editedAt ?: (document.onCard.field ?: selection)?.let { scene.printedBox(it) }
                pickedBounds?.let { drawPartOutline(view.toScreen(it), colors.primary, dashed = false, card) }
                val hoverBox = hoveredField?.let { scene.printedBoxAt(it) } ?: hoveredPart?.bounds
                if (hoverBox != null && hoverBox != pickedBounds) {
                    drawPartOutline(view.toScreen(hoverBox), colors.onSurface.copy(alpha = HOVER_ALPHA), dashed = true, card)
                }
            }
            if (onCard != null) OnCardEditor(onCard, document, view, scene, focus)
        }
        LaidOutInTurn {
            PreviewTopBar(
                chips = {
                    if (layers.isNotEmpty()) LayerMenu(layers, shown, onChange = { document.shownLayers = it })
                },
                menu = { CardFileMenu(document.title, document.dirty, actions.busy, menuItems) },
                modifier = Modifier.align(Alignment.TopStart),
            )
        }
        if (document.fresh) {
            LaidOutInTurn {
                StartPrompt(
                    document.prefs.recentCards,
                    opens = opens,
                    onLoad = actions::open,
                    onNew = {
                        document.fresh = false
                        document.pick("name")
                    },
                    onOpenRecent = actions::openRecent,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
            }
        }
        content()
        LaidOutInTurn { ZoomBar(view, Modifier.align(Alignment.BottomEnd).padding(12.dp)) }
    }
}

/**
 * Where the field box [hit] (one of a field's hit boxes) is printed, which its outline goes round and its editor is pinned
 * under: the scene's own box for the field ([PreviewScene.printedBox], its ink) where that is this box, or this box itself
 * for a field printed in several places (a battlefield's rules, printed again upside down).
 */
internal fun PreviewScene.printedBoxAt(hit: CardHitMap.Field): Rect = printedBoxAt(hit.id, hit.rect())

/** [printedBoxAt], for the box [box] (in card units) of field [id]. */
internal fun PreviewScene.printedBoxAt(id: String, box: Rect): Rect = printedBox(id)?.takeIf { it.overlaps(box) } ?: box

/** End padding for overlays along the bottom of the preview, keeping them clear of the zoom bar. */
val ZoomBarRoom = 232.dp

/**
 * The field under [at], in card units: the smallest field box there, unless [part], the part under [at], is a picture
 * smaller than it, placed over the field. Other parts (the frame, the field's own text) never hide a field: a field's box
 * is where it's laid out, which is often bigger than its text, and it's there even when the field is empty. Null when the
 * scene gives no hit boxes.
 */
internal fun PreviewScene.fieldAt(at: Offset, part: PreviewPart?): CardHitMap.Field? = hits?.at(at.x, at.y)?.takeIf { field ->
    part == null || pictureIndex(part.key) == null || field.area <= part.bounds.width * part.bounds.height
}

/**
 * Delete removes the picked picture, Enter focuses the picked part's field, and Escape closes the editor on the card,
 * or else clears the pick.
 */
private fun paneKey(key: Key, document: CardDocument<*>, deletePicked: () -> Boolean): Boolean = when (key) {
    Key.Delete, Key.Backspace -> deletePicked()
    Key.Escape -> when {
        document.onCard.field != null -> {
            document.onCard.close()
            true
        }
        else -> document.picked?.let { document.picked = null } != null
    }
    Key.Enter, Key.NumPadEnter -> document.picked?.let { part -> document.pick(part) } != null
    else -> false
}

/** The viewport behind the card: pure black, in every card editor . */
val PreviewBackground = Color.Black

private const val HOVER_ALPHA = 0.7f
private const val PICTURE_WHEEL_STEP = 1.06
const val MIN_PICTURE_SCALE = 0.05
const val MAX_PICTURE_SCALE = 20.0
