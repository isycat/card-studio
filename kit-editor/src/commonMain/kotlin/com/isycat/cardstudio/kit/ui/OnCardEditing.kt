package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import com.isycat.cardstudio.kit.card.CardHitMap
import com.isycat.cardstudio.kit.editor.CardDocument

/** What a field opens when it's edited where it's printed. */
sealed interface OnCardEdit {
    /** Controls over the card, under [label], [width] wide, with the key that finishes them, [finishedBy], named under them. */
    class Panel(val label: String, val finishedBy: String?, val width: Dp, val content: @Composable ColumnScope.() -> Unit) : OnCardEdit

    /** Choices at the field, as a menu (a type symbol, a rarity mark). */
    class Menu(val options: List<PickOption<String?>>, val selected: String?, val onSelect: (String?) -> Unit) : OnCardEdit

    companion object {
        /** The key of a [Panel] whose first field is one line: Enter there finishes it. */
        const val ENTER_FINISHES = "Enter"

        /** The key of a [Panel] whose first field has several lines, where Enter starts another line. */
        const val ESCAPE_FINISHES = "Esc"
    }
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

    /**
     * What [field]'s editor is called: fields that open one editor have one name, and count as one stop for Tab. By default
     * each field has its own.
     */
    fun editorOf(field: String): String = field

    /** The part [field] belongs to, picked in the panels while it's edited. By default the text before its first `:`. */
    fun partOf(field: String): String = field.substringBefore(':')

    /** Whether Tab in the editor stops at [field]. By default every field that [edits] says is edited on the card. */
    fun stopsAt(field: CardHitMap.Field, hits: CardHitMap): Boolean = edits(field.id)
}

/**
 * Editing a card where it's printed: a click on a field opens its editor over the preview ([fields] says what it
 * offers), and picks the field's part in the panels without taking the typing from the editor. Tab steps through the
 * editor's rows and then to the next field on the card, and Escape (the pane's) closes it. The state is [document]'s [CardDocument.onCard].
 */
class OnCardEditing(private val document: CardDocument<*>, private val parts: PartFields, val fields: OnCardFields) {
    /**
     * Opens [field]'s editor on the card, at [box] (the one of its boxes that was clicked, in card units), and picks its
     * part in the panels. The keyboard goes to the editor's [row], by default the one named as the field.
     */
    fun open(field: String, box: Rect? = null, row: String? = null) = open(field, box, EditStart.Row(row ?: field))

    /** [open]s [field] as clicked at [at], in card units. */
    internal fun open(field: CardHitMap.Field, at: Offset) = open(field.id, field.sideAt(at.x, at.y).rect(), field.rowAt(at.x, at.y))

    private fun open(field: String, box: Rect?, start: EditStart) {
        document.onCard.edit(field, box, start)
        val part = fields.partOf(field)
        val row = (start as? EditStart.Row)?.name
        document.pick(part, field = listOfNotNull(row, field).firstOrNull(parts::has) ?: part, focus = false)
    }

    /** The keyboard went to a row of the open editor that edits [part]. */
    internal fun rowOf(part: String) {
        val open = document.onCard.field ?: return
        if (fields.editorOf(part) == fields.editorOf(open)) document.onCard.moveTo(part)
    }

    /** Closes the editor on the card and picks [part], as a click on something that isn't a field does: the card keeps the keyboard. */
    fun close(part: String?) {
        document.onCard.close()
        document.pick(part, focus = false)
    }

    /**
     * Tab on the card: opens the next field printed on it, or the one before when [back], from the field that is edited or
     * was finished last and is still picked. False where there is none.
     */
    fun step(hits: CardHitMap, back: Boolean): Boolean {
        val from = document.onCard.field ?: document.onCard.last?.takeIf { fields.partOf(it) == document.picked } ?: return false
        val next = hits.step(from, back, fields::editorOf) { fields.stopsAt(it, hits) } ?: return false
        open(next.id, next.sideAt(next.left, next.bottom).rect(), if (back) EditStart.Last else EditStart.First)
        return true
    }
}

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
    // It stays there while the keyboard goes through its rows.
    val box = remember(state.opened) {
        val clicked = state.box
        val ring = hits.of(field)?.takeIf { it.hole != null }
        when {
            // Beside the side of the border that was clicked, not beside the whole card.
            ring != null -> clicked ?: ring.sideAt(ring.left, ring.bottom).rect()
            clicked != null -> scene.printedBoxAt(field, clicked)
            else -> scene.printedBox(field)
        }
    }
    if (edit == null || box == null) return
    when (edit) {
        is OnCardEdit.Panel ->
            PreviewFieldEditor(
                state,
                view,
                box,
                edit.label,
                edit.finishedBy,
                edit.width,
                close,
                onStep = { back -> editing.step(hits, back) },
                onRow = editing::rowOf,
                content = edit.content,
            )
        is OnCardEdit.Menu -> PreviewFieldMenu(state, view, box, edit.options, edit.selected, edit.onSelect, close)
    }
}
