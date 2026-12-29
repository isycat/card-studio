package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuDropdownProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.PopupPositionProvider
import com.isycat.cardstudio.kit.platform.clipboardContents
import com.isycat.cardstudio.kit.platform.copyText
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Menu
import com.isycat.compose.ditto.MenuEntry
import com.isycat.compose.ditto.MenuItem
import com.isycat.compose.ditto.MenuLine
import kotlinx.coroutines.CompletableDeferred

/** [content], a text field, with [menu] on a right press in place of the system toolkit's. The field shows it ([TextMenu.Shown]). */
@Composable
internal fun WithTextMenu(menu: TextMenu, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalTextContextMenuDropdownProvider provides menu, content = content)

private fun textMenu(text: TextFieldValue, onChange: (TextFieldValue) -> Unit): List<MenuEntry> {
    val chosen = text.selection
    fun replaced(by: String) =
        onChange(TextFieldValue(text.text.replaceRange(chosen.min, chosen.max, by), TextRange(chosen.min + by.length)))
    fun copy() = runCatching { copyText(text.text.substring(chosen.min, chosen.max)) }.isSuccess
    val pasted = runCatching { clipboardContents()?.text }.getOrNull()
    return listOf(
        MenuItem("Cut", DittoIcons.ContentCut, "Ctrl+X", enabled = !chosen.collapsed, why = NOTHING_CHOSEN) { if (copy()) replaced("") },
        MenuItem("Copy", DittoIcons.ContentCopy, "Ctrl+C", enabled = !chosen.collapsed, why = NOTHING_CHOSEN) { copy() },
        MenuItem("Paste", DittoIcons.ContentPaste, "Ctrl+V", enabled = !pasted.isNullOrEmpty(), why = "The clipboard has no text.") {
            replaced(pasted.orEmpty())
        },
        MenuLine,
        MenuItem("Select all", keys = "Ctrl+A", enabled = text.text.isNotEmpty(), why = "The field is empty.") {
            onChange(text.copy(selection = TextRange(0, text.text.length)))
        },
    )
}

private const val NOTHING_CHOSEN = "No text is selected."

/** The program's own menu of a text field, opened where the field was pressed. */
internal class TextMenu : TextContextMenuProvider {
    private class Open(at: IntOffset) : TextContextMenuSession {
        val closed = CompletableDeferred<Unit>()
        val place = AtPress(at)

        override fun close() {
            closed.complete(Unit)
        }
    }

    private var around: LayoutCoordinates? = null
    private var open by mutableStateOf<Open?>(null)

    /** Where the menu opens. */
    fun place(): Modifier = Modifier.onGloballyPositioned { around = it }

    /** The menu while it is open, in the box of [place]: [text] is what the field holds, and [onChange] takes what Cut and Paste make of it. */
    @Composable
    fun Shown(text: TextFieldValue, onChange: (TextFieldValue) -> Unit) {
        open?.let { open -> Menu({ open.close() }, open.place) { textMenu(text, onChange) } }
    }

    override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
        val at = around?.takeIf { it.isAttached }?.let(dataProvider::position) ?: Offset.Zero
        val menu = Open(at.round())
        open = menu
        try {
            menu.closed.await()
        } finally {
            if (open === menu) open = null
        }
    }
}

/** At [point] of what the menu belongs to, turned away from the window's edges. */
private class AtPress(private val point: IntOffset) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val at = anchorBounds.topLeft + point
        fun turned(from: Int, length: Int, room: Int) = (
            if (from + length <=
                room
            ) {
                from
            } else {
                from - length
            }
            ).coerceIn(0, maxOf(0, room - length))
        return IntOffset(turned(at.x, popupContentSize.width, windowSize.width), turned(at.y, popupContentSize.height, windowSize.height))
    }
}
