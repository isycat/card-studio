package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.card.CardHitMap
import kotlin.math.roundToInt

// Editing a card where it's printed: the field under a click on the preview ([CardHitMap]) is edited there, in a small
// panel pinned to it, or picked from a menu at it. The controls inside are the panel's own, so a card edits the same way
// on it as beside it.

/** The field's box as the preview draws and hit-tests it. */
fun CardHitMap.Field.rect(): Rect = Rect(left, top, right, bottom)

/**
 * Which field is being edited on the card itself, as the hit map names it, and where its editor sits on the preview, so
 * the preview's own clicks and drags leave the editor alone ([holds]). One of these lives beside the preview's
 * [PreviewView], for as long as the editor tab does.
 */
class PreviewEditing {
    /** The field being edited on the card, or null when none is. */
    var field by mutableStateOf<String?>(null)
        private set

    /**
     * Which of the field's boxes it's edited at, in card units: the one clicked, for a field printed in several places (a
     * rules text printed twice); null to place it at the field's own box.
     */
    var box by mutableStateOf<Rect?>(null)
        private set

    /** Where its editor sits on the preview, in the preview's own pixels; null while it hasn't been placed. */
    var bounds by mutableStateOf<Rect?>(null)
        internal set

    /** Opens [field]'s editor on the card, at [box] when it's printed in several places, or closes the open one with null. */
    fun edit(field: String?, box: Rect? = null) {
        if (field != this.field || box != this.box) bounds = null
        this.field = field
        this.box = box.takeIf { field != null }
    }

    fun close() = edit(null)

    /** Whether the editor covers [point] (in the preview's pixels), so the preview should leave the press alone. */
    fun holds(point: Offset): Boolean = field != null && bounds?.contains(point) == true
}

/**
 * The control that edits one field where it's printed: a small panel over the preview, pinned under the field's box
 * ([box], in card units) and following the card as it's zoomed and panned. It opens with its first control focused, so
 * typing goes straight in; Escape closes it ([onClose]), and Tab steps to the next field on the card ([onStep]) rather
 * than to the next control, as it does in the panels.
 *
 * [label] names the field above the control, with [hint] on the right (what Enter and Escape do). [topRoom] and
 * [bottomRoom] keep it clear of the preview's own controls, the layer chips above and the zoom bar below.
 */
@Composable
fun PreviewFieldEditor(
    editing: PreviewEditing,
    view: PreviewView,
    box: Rect,
    label: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = EditorWidth,
    hint: String? = null,
    topRoom: Dp = 0.dp,
    bottomRoom: Dp = 0.dp,
    onStep: ((back: Boolean) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val field = editing.field
    val target = view.toScreen(box)
    Layout(
        modifier = modifier.fillMaxSize(),
        content = {
            OverlaySurface(
                solid = true,
                modifier = Modifier
                    .onGloballyPositioned { editing.bounds = it.boundsInParent() }
                    .focusRequester(focus)
                    .focusGroup()
                    .onPreviewKeyEvent { event ->
                        val plain = !event.isCtrlPressed && !event.isMetaPressed && !event.isAltPressed
                        when {
                            event.type != KeyEventType.KeyDown -> false
                            event.key == Key.Escape -> {
                                onClose()
                                true
                            }
                            event.key == Key.Tab && plain && onStep != null -> {
                                onStep(event.isShiftPressed)
                                true
                            }
                            else -> false
                        }
                    },
            ) {
                Column(
                    Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            label,
                            Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (hint != null) {
                            Spacer(Modifier.width(12.dp))
                            Text(hint, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
                        }
                    }
                    // A group of the panels shown here doesn't say its heading again under this one.
                    CompositionLocalProvider(LocalHeading provides label) { content() }
                }
            }
        },
    ) { measurables, constraints ->
        val edge = EditorEdge.roundToPx()
        val panel = measurables.first().measure(editorConstraints(constraints, width.roundToPx(), edge))
        val band = edge + topRoom.roundToPx()..constraints.maxHeight - edge - bottomRoom.roundToPx()
        val across = across(view, constraints.maxWidth, panel.width)
        val (x, y) = place(IntSize(panel.width, panel.height), target, across, band)
        layout(constraints.maxWidth, constraints.maxHeight) { panel.place(x, y) }
    }
    // Opening the editor, or moving it on to another field, puts the caret in its first control.
    LaunchedEffect(field) { runCatching { focus.requestFocus() } }
}

/**
 * The choices for one field, as a menu at the field's box on the card ([box], in card units): what a type symbol, a
 * rarity mark or an energy cost offers when it's clicked. Picking one, or clicking away, closes it ([onClose]).
 *
 * The menu is as wide as its widest choice, at least [width] ([pickerMenu]), and is kept over the preview rather than over
 * the panels beside it, by the width it's laid out at; [topRoom] and [bottomRoom] keep it clear of the preview's own
 * controls, as the field editor's do.
 */
@Composable
fun <T> PreviewFieldMenu(
    editing: PreviewEditing,
    view: PreviewView,
    box: Rect,
    options: List<PickOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = MenuWidth,
    topRoom: Dp = 0.dp,
    bottomRoom: Dp = 0.dp,
) {
    val target = view.toScreen(box)
    // The width the menu is laid out at, once it has been: until then, the least it can be.
    var laidOut by remember { mutableIntStateOf(0) }
    Layout(
        modifier = modifier.fillMaxSize(),
        content = {
            Box(Modifier.size(1.dp).onGloballyPositioned { editing.bounds = it.boundsInParent() }) {
                PopupMenu(
                    expanded = true,
                    onDismissRequest = onClose,
                    modifier = Modifier.pickerMenu(width).onSizeChanged {
                        laidOut =
                            it.width
                    },
                ) {
                    PickerMenuItems(options, selected) { value ->
                        onSelect(value)
                        onClose()
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val anchor = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val edge = EditorEdge.roundToPx()
        val menu = maxOf(laidOut, width.roundToPx())
        val across = across(view, constraints.maxWidth, menu)
        val x = target.left.roundToInt().coerceIn(across.first, maxOf(across.first, across.last - menu))
        val foot = constraints.maxHeight - edge - bottomRoom.roundToPx()
        val y = target.bottom.roundToInt().coerceIn(edge + topRoom.roundToPx(), maxOf(edge, foot))
        layout(constraints.maxWidth, constraints.maxHeight) { anchor.place(x, y) }
    }
}

// The panel is as wide as asked for, or as the preview allows, and at least as wide as a control needs.
private fun editorConstraints(constraints: Constraints, wanted: Int, edge: Int): Constraints {
    val room = (constraints.maxWidth - 2 * edge).coerceAtLeast(1)
    val w = wanted.coerceAtMost(room)
    return Constraints(minWidth = w, maxWidth = w, minHeight = 0, maxHeight = constraints.maxHeight)
}

// Under the field, or over it when the foot of the preview is in the way, lined up with its middle and kept in [band].
private fun Density.place(size: IntSize, target: Rect, across: IntRange, band: IntRange): Pair<Int, Int> {
    val gap = EditorGap.roundToPx()
    val x = (target.center.x - size.width / 2).roundToInt().coerceIn(across.first, maxOf(across.first, across.last - size.width))
    val below = target.bottom.roundToInt() + gap
    val above = target.top.roundToInt() - gap - size.height
    val y =
        when {
            below + size.height <= band.last -> below
            above >= band.first -> above
            else -> (band.last - size.height).coerceAtLeast(band.first)
        }
    return x to y
}

// Where an editor [width] wide may sit across the preview ([room] wide): over the card, just inside its edges, when it
// fits there, so it reads as part of the card; anywhere on the preview otherwise, as at a high zoom.
private fun Density.across(view: PreviewView, room: Int, width: Int): IntRange {
    val edge = EditorEdge.roundToPx()
    val inset = EditorGap.roundToPx()
    val card = view.toScreen(Rect(Offset.Zero, view.card))
    val left = maxOf(card.left.roundToInt() + inset, edge)
    val right = minOf(card.right.roundToInt() - inset, room - edge)
    return if (right - left >= width) left..right else edge..room - edge
}

/** How wide a field's editor is on the card, unless it asks for another width. */
val EditorWidth = 300.dp

/** How wide a field's menu of choices is on the card, unless it asks for another width. */
val MenuWidth = 220.dp

private val EditorEdge = 12.dp
private val EditorGap = 8.dp
