package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.editor.CardDocument

/**
 * A game's map from the parts of its card, as its scene names them (`name`, `art:0`), to where they're edited: the
 * field ([fieldOf]), the side panel section that field is in ([sectionOf]), and whether picking it focuses it
 * ([focusesOnPick]; a picture's or a move's box is only scrolled to and outlined).
 */
interface PartMap {
    fun fieldOf(part: String): String

    fun sectionOf(field: String): String

    fun focusesOnPick(field: String): Boolean
}

/**
 * Where each part of the card is edited in the side panels, so a part clicked in the preview can open its section,
 * scroll its field into view and focus it. Fields register themselves with [partField] and [partArea]; [map] says which
 * field edits a part.
 */
@OptIn(ExperimentalFoundationApi::class)
class PartFields(private val document: CardDocument<*>, val map: PartMap) {
    private class Entry(val focus: FocusRequester?, val bring: BringIntoViewRequester, val clearance: Float) {
        var size = IntSize.Zero
    }

    private val entries = mutableMapOf<String, Entry>()

    private fun register(part: String, entry: Entry) {
        entries[part] = entry
    }

    private fun unregister(part: String, entry: Entry) {
        if (entries[part] === entry) entries.remove(part)
    }

    /** Whether [part]'s field is composed, so it can be shown. */
    fun has(part: String): Boolean = part in entries

    /**
     * Scrolls [part]'s field into view, with [SCROLL_CLEARANCE] above and below it, and focuses it when [focus] and it
     * takes focus. False when it isn't composed.
     */
    suspend fun show(part: String, focus: Boolean): Boolean {
        val entry = entries[part] ?: return false
        val size = entry.size
        if (size == IntSize.Zero) {
            entry.bring.bringIntoView()
        } else {
            entry.bring.bringIntoView(Rect(0f, -entry.clearance, size.width.toFloat(), size.height + entry.clearance))
        }
        if (focus) entry.focus?.let { runCatching { it.requestFocus() } }
        return true
    }

    /** Picks [part] in the preview while a control has focus, so its box is outlined there. */
    internal fun selects(part: String): Modifier = Modifier.onFocusChanged { if (it.hasFocus) document.picked = part }

    @Composable
    internal fun entry(part: String, focusable: Boolean): Modifier {
        val focus = remember { FocusRequester() }
        val bring = remember { BringIntoViewRequester() }
        val clearance = with(LocalDensity.current) { SCROLL_CLEARANCE.toPx() }
        val entry = remember(focus, bring, focusable, clearance) { Entry(focus.takeIf { focusable }, bring, clearance) }
        DisposableEffect(part, entry) {
            register(part, entry)
            onDispose { unregister(part, entry) }
        }
        // The same modifier while the entry is, so a field given it can skip recomposing when nothing else changed.
        return remember(entry) {
            val withBring = Modifier.bringIntoViewRequester(entry.bring).onSizeChanged { entry.size = it }
            entry.focus?.let(withBring::focusRequester) ?: withBring
        }
    }
}

/** The [PartFields] of the editor being shown. */
val LocalPartFields = staticCompositionLocalOf<PartFields> { error("No editor is being shown") }

/**
 * Registers this control as [part]'s field (or one of its fields, named [field]): it's scrolled to and focused when the
 * part is clicked in the preview, and it picks the part while it has focus. In an editor on the card it is that editor's row
 * [field], outlined where [part] is printed while it has focus.
 */
@Composable
fun Modifier.partField(part: String, field: String = part): Modifier {
    LocalEditorRows.current?.let { return this.then(it.row(part, field)) }
    val fields = LocalPartFields.current
    return this.then(fields.entry(field, focusable = true)).then(remember(fields, part) { fields.selects(part) })
}

/** Registers this area (a move's box, a picture's row) as where [part] is edited, to scroll to when it's clicked. */
@Composable
fun Modifier.partArea(part: String): Modifier = this.then(LocalPartFields.current.entry(part, focusable = false))

/** Picks [part] in the preview while this control has focus, so its box is outlined there. */
@Composable
fun Modifier.selectsPart(part: String): Modifier {
    LocalEditorRows.current?.let { return this.then(it.row(part, name = null)) }
    val fields = LocalPartFields.current
    return this.then(remember(fields, part) { fields.selects(part) })
}

/** Room kept above and below a field brought into view, clear of the panel's scroll hints that fade its edges. */
private val SCROLL_CLEARANCE = 48.dp
