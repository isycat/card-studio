package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties

/** A word a field offers in place of the one being typed: [text] replaces [replaces], and [detail] says what it is. */
data class Suggestion(val text: String, val replaces: IntRange, val detail: String? = null) {
    /** [field] with this put in and a space after it, and where the caret goes: after that space. */
    fun applyTo(field: String): Pair<String, Int> {
        val after = field.substring(replaces.last + 1)
        val start = replaces.first
        return field.substring(0, start) + text + (if (after.startsWith(" ")) after else " $after") to start + text.length + 1
    }
}

/** What a key does to a field's suggestions. */
sealed interface SuggestionKey {
    /** Highlights suggestion [to]. */
    data class Move(val to: Int) : SuggestionKey

    /** Puts the highlighted one in. */
    data object Accept : SuggestionKey

    /** Closes the list. */
    data object Close : SuggestionKey
}

/**
 * What [event] does while [count] suggestions are listed with [highlighted] lit: Down and Up move (round from the end
 * to the start), Enter takes it, Escape closes the list. Null leaves the key to the field: there's no list, or it's
 * another key.
 */
fun suggestionKey(event: KeyEvent, count: Int, highlighted: Int): SuggestionKey? {
    val plain = !event.isShiftPressed && !event.isCtrlPressed && !event.isMetaPressed && !event.isAltPressed
    if (count == 0 || !plain || event.type != KeyEventType.KeyDown) return null
    return when (event.key) {
        Key.DirectionDown -> SuggestionKey.Move((highlighted + 1) % count)
        Key.DirectionUp -> SuggestionKey.Move((highlighted + count - 1) % count)
        Key.Enter, Key.NumPadEnter -> SuggestionKey.Accept
        Key.Escape -> SuggestionKey.Close
        else -> null
    }
}

/**
 * The suggestions under a field, in the panels' dense menu rows, with what each is at the right and the [highlighted]
 * one lit. The menu doesn't take focus, so typing carries on in the field. It's at least [width] wide, lined up under
 * the field. [text] shows a suggestion (a field with icon markup draws its icons); a long one takes a second line.
 */
@Composable
fun SuggestionMenu(
    offered: List<Suggestion>,
    highlighted: Int,
    width: Dp,
    onPick: (Suggestion) -> Unit,
    onDismiss: () -> Unit,
    text: @Composable (String) -> Unit = {
        Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    },
) {
    val colors = MaterialTheme.colorScheme
    PopupMenu(
        expanded = offered.isNotEmpty(),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false),
        // As wide as its suggestions, up to a picker's widest menu; a longer one ends with an ellipsis.
        modifier = Modifier.widthIn(min = width, max = maxOf(width, MenuMaxWidth)),
    ) {
        offered.forEachIndexed { i, suggestion ->
            // A row of its own rather than a menu item, whose least height is a touch screen's.
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = MenuEntryHeight)
                    .background(if (i == highlighted) colors.secondaryContainer else Color.Transparent)
                    .clickable { onPick(suggestion) }
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) { text(suggestion.text) }
                suggestion.detail?.let { detail ->
                    Text(
                        detail,
                        Modifier.padding(start = 24.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
