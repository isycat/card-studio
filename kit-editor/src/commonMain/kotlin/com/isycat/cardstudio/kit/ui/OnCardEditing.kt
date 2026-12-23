package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.card.CardHitMap
import com.isycat.cardstudio.kit.editor.CardDocument

/** What a field opens when it's edited where it's printed. */
sealed interface OnCardEdit {
    /** Controls over the card, under [label], [width] wide, with [hint] saying what finishes them. */
    class Panel(val label: String, val hint: String?, val width: Dp, val content: @Composable ColumnScope.() -> Unit) : OnCardEdit

    /** Choices at the field, as a menu (a type symbol, a rarity mark). */
    class Menu(val options: List<PickOption<String?>>, val selected: String?, val onSelect: (String?) -> Unit) : OnCardEdit
}

/**
 * A game's fields that are edited where they're printed. Fields are named as the renderer's [CardHitMap] names them,
 * which is how the panels name them too (`name`, `move:1:text`).
 */
interface OnCardFields {
    /** Whether [field] is edited on the card. */
    fun edits(field: String): Boolean

    /** What [field] opens, or null for nothing. [onClose] finishes the controls that finish themselves (Enter). */
    fun of(field: String, onClose: () -> Unit): OnCardEdit?

    /** The part [field] belongs to, picked in the panels while it's edited. By default the text before its first `:`. */
    fun partOf(field: String): String = field.substringBefore(':')

    /** Whether Tab in the editor stops at [field]. By default every field that [edits] says is edited on the card. */
    fun stopsAt(field: CardHitMap.Field, hits: CardHitMap): Boolean = edits(field.id)
}

/**
 * Editing a card where it's printed: a click on a field opens its editor over the preview ([fields] says what it
 * offers), and picks the field's part in the panels without taking the typing from the editor. Tab steps to the next
 * field on the card, and Escape (the pane's) closes it. The state is [document]'s [CardDocument.onCard].
 */
class OnCardEditing(private val document: CardDocument<*>, private val parts: PartFields, val fields: OnCardFields) {
    /**
     * Opens [field]'s editor on the card, at [box] (the one of its boxes that was clicked, in card units), and picks its
     * part in the panels.
     */
    fun open(field: String, box: Rect? = null) {
        document.onCard.edit(field, box)
        val part = fields.partOf(field)
        document.pick(part, field = if (parts.has(field)) field else part, focus = false)
    }

    /** Closes the editor on the card and picks [part], as a click on something that isn't a field does. */
    fun close(part: String?) {
        document.onCard.close()
        document.pick(part)
    }

    /** Tab in the editor: opens the next field printed on the card, or the one before when [back]. */
    fun step(hits: CardHitMap, back: Boolean) {
        val from = document.onCard.field ?: return
        val next = hits.step(from, back) { fields.stopsAt(it, hits) } ?: return
        open(next.id, next.rect())
    }
}

/** Room kept clear at the top and bottom of the preview, so an editor on the card isn't put under its controls. */
internal val PreviewTopRoom = 56.dp
internal val PreviewBottomRoom = 64.dp

/**
 * The editor for the field being edited on the card: a panel of controls under it, or a menu of its choices. It stays
 * where the field was printed when it opened ([printedBox]), so a growing text doesn't move it; Escape closes it and
 * gives the preview its keys back ([focus]).
 */
@Composable
internal fun OnCardEditor(
    editing: OnCardEditing,
    document: CardDocument<*>,
    view: PreviewView,
    scene: PreviewScene,
    focus: FocusRequester,
) {
    val field = document.onCard.field
    val hits = scene.hits
    if (field != null && hits != null) FieldEditor(editing, document.onCard, view, scene, hits, field, focus)
}

// The editor of [field], which [OnCardEditor] shows while it's being edited on the card.
@Composable
private fun FieldEditor(
    editing: OnCardEditing,
    state: PreviewEditing,
    view: PreviewView,
    scene: PreviewScene,
    hits: CardHitMap,
    field: String,
    focus: FocusRequester,
) {
    val close = {
        state.close()
        runCatching { focus.requestFocus() }
        Unit
    }
    val edit = editing.fields.of(field, close)
    val clicked = state.box
    val box = remember(field, clicked) { clicked?.let { scene.printedBoxAt(field, it) } ?: scene.printedBox(field) }
    if (edit == null || box == null) return
    when (edit) {
        is OnCardEdit.Panel ->
            PreviewFieldEditor(
                state,
                view,
                box,
                edit.label,
                close,
                width = edit.width,
                hint = edit.hint,
                topRoom = PreviewTopRoom,
                bottomRoom = PreviewBottomRoom,
                onStep = { back -> editing.step(hits, back) },
                content = edit.content,
            )
        is OnCardEdit.Menu ->
            PreviewFieldMenu(
                state,
                view,
                box,
                edit.options,
                edit.selected,
                edit.onSelect,
                close,
                topRoom = PreviewTopRoom,
                bottomRoom = PreviewBottomRoom,
            )
    }
}
