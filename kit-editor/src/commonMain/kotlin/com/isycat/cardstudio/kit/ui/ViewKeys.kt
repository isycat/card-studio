package com.isycat.cardstudio.kit.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import com.isycat.compose.ditto.AroundView
import com.isycat.compose.ditto.Edge
import com.isycat.compose.ditto.LocalViewPanels
import com.isycat.compose.ditto.ViewPanels

/**
 * Round the editor's card and panels: Tab hides the panels and shows them again while the card has the keyboard, and F6 and
 * Shift+F6 go round the left panels, the card ([view]) and the right panels. A program that draws the editor itself has
 * these keys for its whole window. One that shows it as a loaded module knows nothing of its panels, so they are here.
 */
@Composable
internal fun ViewKeys(view: FocusRequester, content: @Composable () -> Unit) {
    if (LocalViewPanels.current != null) return content()
    val panels = remember { ViewPanels() }
    val mode = LocalInputModeManager.current
    val round = Modifier.onKeyEvent { event ->
        val plain = !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed
        val turns = event.type == KeyEventType.KeyDown && event.key == Key.F6 && plain
        // As by Tab: after a press of the pointer no ring would show where the keyboard went.
        if (turns) mode.requestInputMode(InputMode.Keyboard)
        turns && panels.turn(if (event.isShiftPressed) -1 else 1, view)
    }
    AroundView(round, panels) { content() }
}

/**
 * Gives the keyboard to the next part with something that takes it. Past the last one it goes to the first and gives false:
 * the key is then the program's, for the other parts of its window, and the round goes on from there when it comes back.
 */
private fun ViewPanels.turn(step: Int, view: FocusRequester): Boolean {
    // Null is the card, between the two sides.
    val parts = listOf(Edge.Left, null, Edge.Right)
    fun enter(at: Int): Boolean = parts[at]?.let(::enter) ?: view.requestFocus()
    var at = parts.indexOf(within) + step
    while (at in parts.indices) {
        if (enter(at)) return true
        at += step
    }
    at = at.mod(parts.size)
    while (at in parts.indices && !enter(at)) at += step
    return false
}
