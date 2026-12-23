package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The width of the card editors' left pane, the card's design and artwork: the same in every card plugin. */
val LeftPanelWidth = 320.dp

/** The width of the card editors' right pane, the card's words: the same in every card plugin. */
val RightPanelWidth = 440.dp

/** The narrowest the card preview gets beside both panes; with less room, the panes are shown one at a time. */
val MinPreviewWidth = 320.dp

/**
 * The card editor tab's layout, as cardSTUDIO's sheet is laid out: [left] (the design and artwork pane), the [preview]
 * taking the room between, and [right] (the words pane), with a divider between each. Each slot is handed the modifier
 * that gives its pane its width and the full height.
 *
 * Where the three don't fit side by side (a phone, or a tablet held upright), the panes are shown one at a time, the
 * card first, with a bar of tabs over them to switch: Design, Card and Text. Each pane then fills the room.
 */
@Composable
fun EditorPanes(
    left: @Composable (Modifier) -> Unit,
    preview: @Composable (Modifier) -> Unit,
    right: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxWidth >= LeftPanelWidth + RightPanelWidth + MinPreviewWidth) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(LeftPanelWidth).fillMaxHeight()) { LaidOutInTurn { left(Modifier.fillMaxSize()) } }
                VerticalDivider()
                preview(Modifier.weight(1f).fillMaxHeight())
                VerticalDivider()
                Box(Modifier.width(RightPanelWidth).fillMaxHeight()) { LaidOutInTurn { right(Modifier.fillMaxSize()) } }
            }
        } else {
            OnePane(left, preview, right)
        }
    }
}

/** One pane at a time under a bar of tabs: the card first. */
@Composable
private fun OnePane(left: @Composable (Modifier) -> Unit, preview: @Composable (Modifier) -> Unit, right: @Composable (Modifier) -> Unit) {
    var shown by remember { mutableStateOf(Pane.CARD) }
    Column(Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = shown.ordinal, containerColor = MaterialTheme.colorScheme.surface) {
            Pane.entries.forEach { pane ->
                Tab(selected = pane == shown, onClick = { shown = pane }, text = { Text(pane.title) })
            }
        }
        HorizontalDivider()
        val fill = Modifier.weight(1f).fillMaxWidth()
        when (shown) {
            Pane.DESIGN -> left(fill)
            Pane.CARD -> preview(fill)
            Pane.TEXT -> right(fill)
        }
    }
}

private enum class Pane(val title: String) {
    DESIGN("Design"),
    CARD("Card"),
    TEXT("Text"),
}
