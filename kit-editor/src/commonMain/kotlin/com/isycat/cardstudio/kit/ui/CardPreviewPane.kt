package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import com.isycat.cardstudio.cards.LocalPictureStage
import com.isycat.cardstudio.kit.card.CardHitMap
import com.isycat.cardstudio.kit.editor.CardDocument
import com.isycat.cardstudio.kit.editor.CardSession
import com.isycat.cardstudio.kit.editor.PictureLayers
import com.isycat.cardstudio.kit.editor.SceneBuilder
import com.isycat.cardstudio.kit.platform.oneThread
import com.isycat.compose.ditto.ContextMenu
import com.isycat.compose.ditto.Ditto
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

    /** What [key] is called, over its outline while it's picked; null leaves that out. */
    fun nameOf(key: String): String? = null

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
 * The card in its editor. Scroll zooms; middle-drag, or a drag that starts off the card, pans. Hovering a part outlines
 * it; clicking picks it and scrolls to its field, which Enter then focuses. Dragging a picked picture moves it, and Alt+scroll resizes it.
 *
 * - [scenes]: the scenes to show; [preview] adapts the newest one.
 * - [layers]: the print layers, bottom first, of which the document's shown ones are drawn.
 * - [exportScale]: export pixels per card unit for a card size; the zoom's 100%.
 * - [onKey]: handles a key before the pane's own keys.
 * - [onCard]: editing fields where they're printed, for a scene that gives its [PreviewScene.hits]. A field under the
 *   pointer then shows a hand and is outlined where it's printed, and a click opens its editor.
 * - [partDrag]: drags for picked parts other than pictures.
 */
class CardView<C : Any, S : Any>(
    val scenes: SceneBuilder<*, S>,
    val pictures: PictureLayers<C>,
    val layers: (C) -> List<String>,
    val exportScale: (Size) -> Float,
    val onKey: (KeyEvent) -> Boolean = { false },
    val onCard: OnCardEditing? = null,
    val partDrag: PartDrag? = null,
    val preview: (S) -> PreviewScene,
)

/** [card] of [session], drawn over the whole editor and fitted in the view's room. [focus] gives it the keyboard. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun <C : Any, S : Any> CardPreviewPane(
    session: CardSession<C>,
    card: CardView<C, S>,
    focus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val document = session.editor
    val view = session.view
    val built = card.scenes.scene
    val newest = remember(built) { built?.let(card.preview) }
    val firsts = rememberFirstDrawings(newest)
    val first = firsts.of(newest)
    val colors = Ditto.colors
    var pointer by remember { mutableStateOf<Offset?>(null) }
    val now by rememberUpdatedState(card)
    LaunchedEffect(newest?.size) {
        val size = newest?.size ?: return@LaunchedEffect
        view.card = size
        view.exportScale = now.exportScale(size)
    }
    val layers = card.layers(document.shown)
    val shown = document.shownLayers.within(layers)
    var pane by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current.density
    val look = first?.let {
        CardLook(it, shown, layers, colors.surfaceHighest.takeIf { !shown.cardOnly }, density, colors.onSurface, card.exportScale(it.size))
    }
    val still = rememberStillCard(card.scenes.dispatcher, look, view, pane) { pointer }
    val scene = first?.let(still::measured)
    val current by rememberUpdatedState(scene)
    // The view and the pointer move many times before another part is under the pointer.
    val hovered by remember { derivedStateOf(structuralEqualityPolicy()) { pointer?.let { current?.under(view.toCard(it)) } } }
    val hoveredField = hovered?.field

    // Where the right button was pressed last: the pointer has left the card for the menu by the time that opens.
    var pressed by remember { mutableStateOf(Offset.Zero) }
    val menu = {
        val field = current?.let { it.fieldAt(pressed, it.partAt(pressed)) }
        cardMenu(
            session,
            card,
            pressed,
            field,
            if (field ==
                null
            ) {
                current?.pictureAt(pressed, card.pictures.count(document.shown))
            } else {
                null
            },
        )
    }
    val focuses = LocalFocusManager.current

    // Tab on the card: true where it went on from a field, false where it is left to the panels.
    fun tabbed(back: Boolean): Boolean = when {
        session.tab.reachedCard -> focuses.moveFocus(if (back) FocusDirection.Previous else FocusDirection.Next)
        session.tab.repeats -> true
        else -> current?.hits?.let { now.onCard?.step(it, back) } == true
    }
    ContextMenu(menu, modifier) {
        Box(
            Modifier
                .fillMaxSize()
                .testTag(PREVIEW_TAG)
                .onSizeChanged { pane = it }
                .clipToBounds()
                .focusRequester(focus)
                .onFocusChanged {
                    if (it.isFocused != session.previewFocused) session.tab.cardFocused(it.isFocused)
                    session.previewFocused = it.isFocused
                }
                .focusable()
                .onKeyEvent { event ->
                    if (event.isTab) return@onKeyEvent tabbed(event.isShiftPressed)
                    event.type == KeyEventType.KeyDown && (now.onKey(event) || paneKey(event.key, document, session.actions::deletePicked))
                }
                .mouseHover { pointer = it?.takeUnless(document.onCard::holds) }
                // A field under the pointer is a click away from being edited.
                .pointerHoverIcon(if (hoveredField != null) PointerIcon.Hand else PointerIcon.Default)
                .onPointerEvent(PointerEventType.Press) { event ->
                    // A right press picks the picture its menu is for.
                    val at = event.changes.first().position
                    if (!event.buttons.isSecondaryPressed || document.onCard.holds(at)) return@onPointerEvent
                    pressed = view.toCard(at)
                    val on = current ?: return@onPointerEvent
                    if (on.fieldAt(pressed, on.partAt(pressed)) != null) return@onPointerEvent
                    on.pictureAt(pressed, now.pictures.count(document.shown))?.let { document.pick("art:$it") }
                }
                .onPointerEvent(PointerEventType.Scroll) { event ->
                    val change = event.changes.first()
                    // Wheel notches, not browser pixels.
                    val steps = event.wheelNotches()
                    val art = pictureIndex(document.picked)
                    if (event.keyboardModifiers.isAltPressed && art != null) {
                        document.scalePicture(now.pictures, art, PICTURE_WHEEL_STEP.pow(-steps.toDouble()))
                    } else {
                        view.zoom(PreviewView.WHEEL_STEP.pow(-steps), change.position)
                    }
                }.pinchToZoom(view)
                .middleDragPans(view)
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
                        val ownDrag = if (onPickedArt || picked == null) null else now.partDrag?.start(picked, at)
                        var moved = false
                        drag(down.id) { change ->
                            val delta = change.position - change.previousPosition
                            if (!moved && (change.position - down.position).getDistance() < viewConfiguration.touchSlop) return@drag
                            moved = true
                            change.consume()
                            when {
                                onPickedArt -> current?.size?.let { document.movePicture(now.pictures, pickedArt, delta / view.scale, it) }
                                // Measured from the drag start so that slow drags don't lose sub-pixel steps.
                                ownDrag != null -> ownDrag((change.position - down.position) / view.scale)
                                else -> view.pan(delta)
                            }
                        }
                        if (moved && onPickedArt) session.sayMoved(now.pictures, pickedArt)
                        if (!moved && !view.pinched) {
                            val field = current?.fieldAt(at, part)
                            val on = now.onCard
                            when {
                                on != null && field != null && on.fields.edits(field.id) -> on.open(field, at)
                                on != null -> on.close(part?.key)
                                else -> document.pick(part?.key, focus = false)
                            }
                        }
                    }
                },
        ) {
            firsts.hidden?.let { part ->
                // Drawn, and wiped before it shows.
                Canvas(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
                    onCard(view) { part.draw(this) }
                    drawRect(Color.Black, blendMode = BlendMode.Clear)
                }
            }
            if (scene != null) {
                // The field being edited is outlined where it's printed; otherwise whatever is picked.
                val edited = document.onCard
                val editedAt = edited.field?.let { f -> edited.box?.let { scene.printedBoxAt(f, it) } }
                val shownPart = edited.field ?: document.picked
                val outlined = editedAt ?: shownPart?.let { scene.printedBox(it) }
                val name = document.picked?.takeIf { edited.field == null }?.let(scene::nameOf)
                val hoverBox = hoveredField?.let { scene.printedBoxAt(it) } ?: hovered?.box
                val picked = outlined?.let { box ->
                    val hole = shownPart?.let { scene.hits?.of(it) }?.hole?.rect()
                    Outline(box, colors.primary, dashed = false, name?.let { text -> partName(text) }, hole)
                }
                val pointed = hoverBox?.let {
                    Outline(it, colors.onSurface.copy(alpha = HOVER_ALPHA), dashed = true, hole = hoveredField?.hole?.rect())
                }
                val outlines = listOfNotNull(picked, pointed?.takeIf { it.box != picked?.box || it.hole != picked.hole })
                CardPictures(still, still.has(look) || !oneThread, outlines, scene, view, pane, Modifier.fillMaxSize()) {
                    val shape = view.cardShape(scene.size, scene.cornerShare)
                    drawCardShadow(shape)
                    look?.drawGround(this, shape)
                    onCard(view) { look?.draw(this) }
                    drawCardEdge(shape, colors.onSurface)
                }
                card.onCard?.let { OnCardEditor(it, document, view, scene, focus) }
            }
        }
    }
}

/** What is under the pointer: a [field], or a part printed in [box]. */
private data class Hovered(val field: CardHitMap.Field?, val box: Rect?)

private fun PreviewScene.under(at: Offset): Hovered {
    val part = partAt(at)
    return Hovered(fieldAt(at, part), part?.bounds)
}

/**
 * The [still] card, or where that is not [ready] what [live] draws, and the [outlines] over it. In a program's window they are pictures on
 * its stage: moving them then draws nothing here.
 */
@Composable
private fun CardPictures(
    still: StillCard,
    ready: Boolean,
    outlines: List<Outline>,
    scene: PreviewScene,
    view: PreviewView,
    pane: IntSize,
    modifier: Modifier,
    live: DrawScope.() -> Unit,
) {
    val density = LocalDensity.current.density
    val drawn = remember(density) { Outlines(density) }
    DisposableEffect(drawn) { onDispose { drawn.close() } }
    val lines by rememberUpdatedState(outlines)
    val shown by rememberUpdatedState(scene)
    val size by rememberUpdatedState(pane)
    val pictures = {
        still.placed(view.origin, view.scale, size) + drawn.placed(lines, shown.size, shown.cornerShare, view, still.scale ?: view.scale)
    }
    val stage = LocalPictureStage.current
    if (stage == null) {
        Canvas(modifier) {
            if (ready) return@Canvas pictures().forEach { it.drawOn(this) }
            live()
            drawn.placed(lines, shown.size, shown.cornerShare, view, view.scale).forEach { it.drawOn(this) }
        }
    } else {
        LaunchedEffect(stage, still, drawn) {
            try {
                snapshotFlow(pictures).collect(stage::show)
            } finally {
                stage.show(emptyList())
            }
        }
    }
}

@Composable
private fun partName(name: String): PartName {
    val colors = Ditto.colors
    val style = Ditto.type.label.copy(color = colors.onPrimaryContainer)
    val measurer = rememberTextMeasurer()
    return remember(name, style, colors, measurer) { PartName(measurer.measure(name, style, maxLines = 1), colors.primaryContainer) }
}

private fun <C : Any> CardSession<C>.sayMoved(pictures: PictureLayers<C>, index: Int) {
    pictures.sourceOf(editor.shown, index)?.let { actions.say("Moved ${pictureFileName(it)}") }
}

/**
 * Where the field box [hit] (one of a field's hit boxes) is printed, which its outline goes round and its editor is pinned
 * under: the scene's own box for the field ([PreviewScene.printedBox], its ink) where that is this box, or this box itself
 * for a field printed in several places (a battlefield's rules, printed again upside down).
 */
internal fun PreviewScene.printedBoxAt(hit: CardHitMap.Field): Rect = printedBoxAt(hit.id, hit.rect())

/** [printedBoxAt], for the box [box] (in card units) of field [id]. */
internal fun PreviewScene.printedBoxAt(id: String, box: Rect): Rect = printedBox(id)?.takeIf { it.overlaps(box) } ?: box

/**
 * The field under [at], in card units: the smallest field box there, unless [part], the part under [at], is a picture
 * smaller than it, placed over the field. Other parts (the frame, the field's own text) never hide a field: a field's box
 * is where it's laid out, which is often bigger than its text, and it's there even when the field is empty. Null when the
 * scene gives no hit boxes.
 */
internal fun PreviewScene.fieldAt(at: Offset, part: PreviewPart?): CardHitMap.Field? = hits?.at(at.x, at.y)?.takeIf { field ->
    part == null || pictureIndex(part.key) == null || field.area <= part.bounds.width * part.bounds.height
}

/** The topmost of the card's [count] pictures under [at], in card units, also where the frame lies over it. */
private fun PreviewScene.pictureAt(at: Offset, count: Int): Int? =
    (count - 1 downTo 0).firstOrNull { boundsOf("art:$it")?.contains(at) == true }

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

private const val HOVER_ALPHA = 0.7f
private const val PICTURE_WHEEL_STEP = 1.06
const val MIN_PICTURE_SCALE = 0.05
const val MAX_PICTURE_SCALE = 20.0
