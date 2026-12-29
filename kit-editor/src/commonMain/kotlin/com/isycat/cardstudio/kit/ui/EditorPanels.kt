package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.isycat.compose.ditto.PanelArea
import com.isycat.compose.ditto.PanelPlaces
import com.isycat.compose.ditto.PanelSpec
import com.isycat.compose.ditto.PropertyRows

/**
 * [part], the part of a card that some of an editor's panels show, as the same object until it differs: a panel given that
 * is not composed again for a change of the rest, as each step of dragging a number is.
 */
@Composable
fun <C> rememberPart(part: C): C = remember(part) { part }

/** The editor's [panels] over the card, at their [places]: moved, sized and folded as every program's are. */
@Composable
internal fun EditorPanels(places: PanelPlaces, panels: List<PanelSpec>, margins: PaddingValues) =
    PanelArea(places, panels.map { it.inRows() }, margins = margins)

/** The panel with its content as rows. */
private fun PanelSpec.inRows() = PanelSpec(key, title, onRename, icon, actions, menu, named, scrolls, iconColor, empty) {
    PropertyRows(Modifier.fillMaxWidth(), content = content)
}
