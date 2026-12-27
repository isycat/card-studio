package com.isycat.cardstudio.kit.ui

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged

/**
 * Whether one of the kit's text fields has focus ([textFieldFocus]), so what's pasted is the field's own. The browser
 * can't tell: the page's focused element is Compose's own hidden text area whenever a key is pressed, in a text field
 * or not, so a paste over the card read as one into a field.
 */
object TextFieldFocus {
    // The field that has focus, or null.
    private var holder by mutableStateOf<Any?>(null)

    val held: Boolean get() = holder != null

    internal fun take(field: Any) {
        holder = field
    }

    internal fun release(field: Any) {
        if (holder === field) holder = null
    }
}

/** Tells [TextFieldFocus] when this text field, or the one within this, has focus. */
fun Modifier.textFieldFocus(): Modifier = composed {
    val field = remember { Any() }
    DisposableEffect(field) { onDispose { TextFieldFocus.release(field) } }
    onFocusChanged { if (it.hasFocus) TextFieldFocus.take(field) else TextFieldFocus.release(field) }
}
