package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.card.CardHitMap
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.Menu
import com.isycat.compose.ditto.Panel
import com.isycat.compose.ditto.Text
import kotlin.math.roundToInt

// Editing a card where it's printed: the field under a click on the preview ([CardHitMap]) is edited there, in a small
// panel pinned to it, or picked from a menu at it. The controls inside are the panels' own, so a card edits the same way
// on it as beside it.

/** The field's box as the preview draws and hit-tests it. */
fun CardHitMap.Field.rect(): Rect = Rect(left, top, right, bottom)

/**
 * Which field is being edited on the card itself, as the hit map names it, and where its editor sits on the preview, so
 * the preview's own clicks and drags leave the editor alone ([holds]).
 */
class PreviewEditing {
    /** The field being edited on the card, or null when none is. */
    var field by mutableStateOf<String?>(null)
        private set

    /** The field edited last, or now. */
    var last: String? = null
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

    /** How often one was opened: each time the keyboard goes to it, also where it was open already. */
    internal var opened by mutableStateOf(0)
        private set

    /** Opens [field]'s editor on the card, at [box] when it's printed in several places, or closes the open one with null. */
    fun edit(field: String?, box: Rect? = null) {
        if (field != this.field || box != this.box) bounds = null
        this.field = field
        if (field != null) {
            last = field
            opened++
        }
        this.box = box.takeIf { field != null }
    }

    fun close() = edit(null)

    /** Whether the editor covers [point] (in the preview's pixels), so the preview should leave the press alone. */
    fun holds(point: Offset): Boolean = field != null && bounds?.contains(point) == true
}

/** What Enter in a text field of one line does where the field names nothing of its own: it closes the editor on the card. Null in the panels. */
internal val LocalFinishes = compositionLocalOf<(() -> Unit)?> { null }

/**
 * The control that edits one field where it's printed: a small panel over the preview, pinned under the field's box
 * ([box], in card units) and following the card as it's zoomed and panned. It opens with its first control focused, so
 * typing goes straight in; Escape closes it ([onClose]), and Tab steps to the next field on the card ([onStep]) rather
 * than to the next control, as it does in the panels. [label] names the field above the control, and [hint] says under it
 * what finishes it.
 */
@Composable
internal fun PreviewFieldEditor(
    editing: PreviewEditing,
    view: PreviewView,
    box: Rect,
    label: String,
    hint: String?,
    width: Dp,
    onClose: () -> Unit,
    onStep: (back: Boolean) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val focus = remember { FocusRequester() }
    val target = view.toScreen(box)
    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            Box(
                Modifier
                    .onGloballyPositioned { editing.bounds = it.boundsInParent() }
                    .onPreviewKeyEvent { event ->
                        val plain = !event.isCtrlPressed && !event.isMetaPressed && !event.isAltPressed
                        when {
                            event.type != KeyEventType.KeyDown -> false
                            event.key == Key.Escape -> {
                                onClose()
                                true
                            }
                            event.key == Key.Tab && plain -> {
                                onStep(event.isShiftPressed)
                                true
                            }
                            else -> false
                        }
                    },
            ) {
                Panel(label, actions = { IconButton(DittoIcons.Close, "Close", onClose) }) {
                    // The keyboard goes to the first control in it, not to the button in its heading.
                    Column(Modifier.focusRequester(focus).focusGroup(), Arrangement.spacedBy(Ditto.sizes.gap)) {
                        // A group of the panels shown here doesn't say its heading again under this one.
                        CompositionLocalProvider(LocalHeading provides label, LocalFinishes provides onClose) { content() }
                    }
                    if (hint != null) Text(hint, style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant)
                }
            }
        },
    ) { measurables, constraints ->
        val gap = EditorGap.roundToPx()
        val room = view.room
        val wide = width.roundToPx().coerceAtMost(room.width.roundToInt()).coerceAtLeast(1)
        val panel = measurables.first().measure(Constraints(minWidth = wide, maxWidth = wide, maxHeight = constraints.maxHeight))
        val (x, y) = place(IntSize(panel.width, panel.height), target, room, gap)
        layout(constraints.maxWidth, constraints.maxHeight) { panel.place(x, y) }
    }
    // Opening the editor, moving it on to another field, or clicking its field again puts the caret in its first control.
    LaunchedEffect(editing.field, editing.opened) { runCatching { focus.requestFocus() } }
}

/**
 * The choices for one field, as a menu at the field's box on the card ([box], in card units): what a type symbol, a
 * rarity mark or an energy cost offers when it's clicked. Picking one, or clicking away, closes it ([onClose]).
 */
@Composable
internal fun <T> PreviewFieldMenu(
    editing: PreviewEditing,
    view: PreviewView,
    box: Rect,
    options: List<PickOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    onClose: () -> Unit,
) {
    val target = view.toScreen(box)
    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            Box(Modifier.size(1.dp).onGloballyPositioned { editing.bounds = it.boundsInParent() }) {
                Menu(onClose) { pickEntries(options, selected, onSelect) }
            }
        },
    ) { measurables, constraints ->
        val anchor = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(constraints.maxWidth, constraints.maxHeight) { anchor.place(target.left.roundToInt(), target.bottom.roundToInt()) }
    }
}

// Under the field, or over it when the foot of the preview is in the way, lined up with its middle and kept in [room].
private fun place(size: IntSize, target: Rect, room: Rect, gap: Int): Pair<Int, Int> {
    val left = room.left.roundToInt()
    val x = (target.center.x - size.width / 2f).roundToInt().coerceIn(left, maxOf(left, room.right.roundToInt() - size.width))
    val below = target.bottom.roundToInt() + gap
    val above = target.top.roundToInt() - gap - size.height
    val top = room.top.roundToInt()
    val y =
        when {
            below + size.height <= room.bottom -> below
            above >= top -> above
            else -> (room.bottom.roundToInt() - size.height).coerceAtLeast(top)
        }
    return x to y
}

private val EditorGap = 8.dp
