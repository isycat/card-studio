package com.isycat.cardstudio.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput

/** A finished click: where the button was let go, and whether it was the secondary (right) button. */
class Click(val position: Offset, val secondary: Boolean)

/**
 * Waits for a mouse button to be pressed and let go again, or null when something else (a drag) used the press. Works
 * from pointer events rather than "down" changes, which only the primary button makes.
 */
suspend fun AwaitPointerEventScope.awaitClick(): Click? {
    var press = awaitPointerEvent()
    while (press.type != PointerEventType.Press) press = awaitPointerEvent()
    val secondary = press.buttons.isSecondaryPressed
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.first()
        if (change.isConsumed) return null
        if (event.type == PointerEventType.Release) return Click(change.position, secondary)
    }
}

/** Calls [onClick] with the pointer's position when this element is right-clicked. */
@Composable
fun Modifier.onRightClick(onClick: (Offset) -> Unit): Modifier {
    val current by rememberUpdatedState(onClick)
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitClick()?.takeIf { it.secondary }?.let { current(it.position) }
        }
    }
}
