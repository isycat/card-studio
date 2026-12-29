package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.PanelPlaces

/**
 * Hides the panels while the editor is too narrow for them beside the card, and shows them again once it is wide enough.
 * Panels the person hid stay hidden, and those the person shows in a narrow editor stay shown.
 */
internal class PanelRoom(private val places: PanelPlaces) {
    private var narrow = false

    /** Whether the panels are hidden for want of room, not by the person. */
    private var hid = false

    /** The editor is [narrow] now, or wide enough. */
    fun fit(narrow: Boolean) {
        if (narrow == this.narrow) return
        this.narrow = narrow
        if (narrow) {
            hid = !places.hidden
            places.hidden = true
        } else {
            if (hid) places.hidden = false
            hid = false
        }
    }

    // The room the panels last took at the left and the right.
    private var left = 0.dp
    private var right = 0.dp

    /**
     * The room kept free of the card at its left and right, where the panels take [left] and [right] now: what they took
     * when they last showed, so that hiding them doesn't move the card. In a [narrow] editor they lie over the card.
     */
    fun beside(left: Dp, right: Dp, narrow: Boolean): Pair<Dp, Dp> {
        if (narrow) return 0.dp to 0.dp
        if (!places.hidden) {
            this.left = left
            this.right = right
        }
        return this.left to this.right
    }

    /** The panels show: hiding them again is then the person's own doing. */
    fun shown() {
        hid = false
    }
}
