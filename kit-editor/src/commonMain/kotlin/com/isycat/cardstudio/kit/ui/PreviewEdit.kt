package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.card.CardHitMap
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.Keycap
import com.isycat.compose.ditto.Menu
import com.isycat.compose.ditto.Panel
import com.isycat.compose.ditto.Text
import kotlin.math.roundToInt

// Editing a card where it's printed: the field under a click on the preview ([CardHitMap]) is edited there, in a small
// panel pinned to it, or picked from a menu at it. The controls inside are the panels' own, so a card edits the same way
// on it as beside it.

/** The field's box as the preview draws and hit-tests it. */
fun CardHitMap.Field.rect(): Rect = Rect(left, top, right, bottom)

internal fun CardHitMap.Box.rect(): Rect = Rect(left, top, right, bottom)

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

    /** Where in the editor opened last the keyboard goes. */
    internal var start: EditStart = EditStart.First
        private set

    /**
     * Opens [field]'s editor on the card, at [box] when it's printed in several places, with the keyboard where [start]
     * says, or closes the open one with null.
     */
    internal fun edit(field: String?, box: Rect? = null, start: EditStart = EditStart.First) {
        if (field != this.field || box != this.box) bounds = null
        this.field = field
        this.start = start
        if (field != null) {
            last = field
            opened++
        }
        this.box = box.takeIf { field != null }
    }

    fun close() = edit(null)

    /** The keyboard went to another row of the open editor, which edits [field]: that is outlined, and the editor stays. */
    internal fun moveTo(field: String) {
        if (this.field == null || field == this.field) return
        this.field = field
        last = field
        box = null
    }

    /** Whether the editor covers [point] (in the preview's pixels), so the preview should leave the press alone. */
    fun holds(point: Offset): Boolean = field != null && bounds?.contains(point) == true
}

/** Where in an editor on the card the keyboard goes when it opens. */
internal sealed interface EditStart {
    data object First : EditStart

    data object Last : EditStart

    /** The row registered as [name] ([partField]), or the first control where there is none. */
    data class Row(val name: String) : EditStart
}

/**
 * The rows of the editor open on the card, as [partField] names them, so it can open with the keyboard in one of them.
 * [onRow] is told the part of the card a row edits when the keyboard goes there.
 */
internal class EditorRows(private val onRow: (part: String) -> Unit) {
    private val rows = mutableMapOf<String, FocusRequester>()

    /** While the editor opens, what was clicked stays outlined, not its row's part. */
    private var opening = false

    /** Puts the keyboard in row [name], or in [first] where there is none. */
    fun open(name: String?, first: FocusRequester) {
        opening = true
        val row = rows[name]
        if (row == null || runCatching { row.requestFocus() }.getOrDefault(false) != true) runCatching { first.requestFocus() }
        opening = false
    }

    /** A control that edits [part], registered as row [name] where it has one. */
    @Composable
    fun row(part: String, name: String?): Modifier {
        val focus = remember { FocusRequester() }
        DisposableEffect(name, focus) {
            if (name != null) rows[name] = focus
            onDispose { if (rows[name] === focus) rows.remove(name) }
        }
        return Modifier.focusRequester(focus).onFocusChanged { if (it.hasFocus && !opening) onRow(part) }
    }
}

/** The rows of the editor on the card that these controls are in; null in the panels. */
internal val LocalEditorRows = staticCompositionLocalOf<EditorRows?> { null }

/** Goes round the buttons at the end of a text field: Tab in an editor on the card goes from field to field, past them. */
@Composable
internal fun Modifier.pastWithTab(): Modifier = if (LocalEditorRows.current == null) this else this.focusProperties { canFocus = false }

/** What Enter in a text field of one line does where the field names nothing of its own: it closes the editor on the card. Null in the panels. */
internal val LocalFinishes = compositionLocalOf<(() -> Unit)?> { null }

/**
 * The control that edits one field where it's printed: a small panel over the preview, pinned under the field's box
 * ([box], in card units) and following the card as it's zoomed and panned. It opens with its first control focused, so
 * typing goes straight in, or with the row [PreviewEditing.start] names; Escape closes it ([onClose]). Tab goes to its next
 * field, and from the last one to the next field on the card ([onStep]); Shift Tab goes the other way. [onRow] is told the
 * part a row edits when the keyboard goes there. [label] names the field above the control, and the
 * key [finishedBy] stands under it as what finishes it.
 */
@Composable
internal fun PreviewFieldEditor(
    editing: PreviewEditing,
    view: PreviewView,
    box: Rect,
    label: String,
    finishedBy: String?,
    width: Dp,
    onClose: () -> Unit,
    onStep: (back: Boolean) -> Unit,
    onRow: (part: String) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val focus = remember { FocusRequester() }
    val moves = LocalFocusManager.current
    val tab = remember { TabStop() }
    val told by rememberUpdatedState(onRow)
    val rows = remember { EditorRows { told(it) } }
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
                                if (!tab.moves(moves, event.isShiftPressed)) onStep(event.isShiftPressed)
                                true
                            }
                            else -> false
                        }
                    },
            ) {
                Panel(label, actions = { IconButton(DittoIcons.Close, "Close", onClose) }) {
                    // The keyboard goes to the first control in it, not to the button in its heading.
                    Column(Modifier.focusRequester(focus).then(tab.edge).focusGroup(), Arrangement.spacedBy(Ditto.sizes.gap)) {
                        // A group of the panels shown here doesn't say its heading again under this one.
                        CompositionLocalProvider(
                            LocalHeading provides label,
                            LocalFinishes provides onClose,
                            LocalEditorRows provides rows,
                        ) {
                            content()
                        }
                    }
                    if (finishedBy != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Keycap(finishedBy)
                            Text("to finish", style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant)
                        }
                    }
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
    // Opening the editor, moving it on to another field, or clicking its field again puts the caret where it starts.
    LaunchedEffect(editing.opened) {
        val start = editing.start
        rows.open((start as? EditStart.Row)?.name, focus)
        if (start == EditStart.Last) {
            var left = MOST_CONTROLS
            while (left-- > 0 && tab.moves(moves, back = false)) Unit
        }
    }
}

/** Tab among an editor's controls. A click elsewhere takes the keyboard as always; only Tab is stopped at the ends. */
private class TabStop {
    private var tabbing = false
    private var atEnd = false

    /** Goes on the group of the controls. */
    val edge = Modifier.focusProperties {
        onExit = {
            if (tabbing) {
                atEnd = true
                cancelFocusChange()
            }
        }
    }

    /** Moves the keyboard to the next control, or the one before when [back]; false at the last. */
    fun moves(focus: FocusManager, back: Boolean): Boolean {
        tabbing = true
        atEnd = false
        val moved = focus.moveFocus(if (back) FocusDirection.Previous else FocusDirection.Next)
        tabbing = false
        return moved && !atEnd
    }
}

/** More controls than any editor on the card has. */
private const val MOST_CONTROLS = 50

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
