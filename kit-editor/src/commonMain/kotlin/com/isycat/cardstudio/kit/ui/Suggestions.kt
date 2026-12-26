package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.pressable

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
 * The suggestions under a field, with what each is at the right and the [highlighted] one lit. The list doesn't take focus,
 * so typing carries on in the field. It's at least [width] wide. [text] shows a suggestion, its icons or picture drawn.
 */
@Composable
fun SuggestionMenu(
    offered: List<Suggestion>,
    highlighted: Int,
    width: Dp,
    onPick: (Suggestion) -> Unit,
    onDismiss: () -> Unit,
    text: @Composable (Suggestion) -> Unit,
) {
    if (offered.isEmpty()) return
    PopupMenu(onDismiss, Modifier.width(maxOf(width, LEAST_WIDTH)), focusable = false) {
        offered.forEachIndexed { i, suggestion ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = Ditto.sizes.menuRow)
                    .focusProperties { canFocus = false }
                    .pressable(
                        ControlShape,
                        ground = if (i ==
                            highlighted
                        ) {
                            Ditto.colors.secondaryContainer
                        } else {
                            Color.Transparent
                        },
                    ) { onPick(suggestion) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                Arrangement.spacedBy(16.dp),
                Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) { text(suggestion) }
                suggestion.detail?.let { Text(it, style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant) }
            }
        }
    }
}

private val LEAST_WIDTH = 280.dp
