package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * The Tab key in a card's editor. It goes from field to field, and hides the panels only when it is pressed anew on the
 * card: not where it brought the keyboard to the card, and not as it repeats while held.
 */
internal class TabKey {
    private var down = false

    /** Whether the press heard last repeats one that is still held. */
    var repeats = false
        private set

    /** Whether the card has the keyboard because Tab went on to it from a field. */
    var reachedCard = false
        private set

    /** Hears every key of the editor before what has the keyboard does. */
    fun heard(event: KeyEvent) {
        if (event.key != Key.Tab) return
        val pressed = event.type == KeyEventType.KeyDown
        repeats = pressed && down
        down = pressed
    }

    /** The card has the keyboard now, or lost it. */
    fun cardFocused(focused: Boolean) {
        reachedCard = focused && down
    }
}

/** Tab pressed, alone or with Shift. */
internal val KeyEvent.isTab: Boolean
    get() = type == KeyEventType.KeyDown && key == Key.Tab && !isCtrlPressed && !isAltPressed && !isMetaPressed
