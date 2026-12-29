package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Edge
import com.isycat.compose.ditto.PanelPlaces

/** The panels an editor has, by their keys: in the [left] and the [right] column, from the top, and those [folded] at first. */
class PanelOrder(val left: List<String>, val right: List<String>, val folded: Set<String> = emptySet()) {
    /** Where they stand, as [saved] had them. */
    internal fun places(saved: String?) =
        PanelPlaces(left, right, folded, mapOf(Edge.Left to LEFT_COLUMN, Edge.Right to RIGHT_COLUMN), saved)

    private companion object {
        val LEFT_COLUMN = 320.dp
        val RIGHT_COLUMN = 360.dp
    }
}
