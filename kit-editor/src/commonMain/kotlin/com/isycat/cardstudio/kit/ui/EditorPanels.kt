package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.Panel
import com.isycat.compose.ditto.PanelSpec
import com.isycat.compose.ditto.PropertyRows
import com.isycat.compose.ditto.ScrollColumn
import com.isycat.compose.ditto.ScrollKind

/** The panels an editor has, by their keys: in the [left] and the [right] column, from the top, and those [folded] at first. */
class PanelOrder(val left: List<String>, val right: List<String>, val folded: Set<String> = emptySet())

/**
 * [part], the part of a card that some of an editor's panels show, as the same object until it differs: a panel given that
 * is not composed again for a change of the rest, as each step of dragging a number is.
 */
@Composable
fun <C> rememberPart(part: C): C = remember(part) { part }

/** Which of [order]'s panels are folded, starting as [saved] had them, and whether they're all [hidden]. */
@Stable
internal class PanelFolds(val order: PanelOrder, saved: String?) {
    private var folded by mutableStateOf(saved?.split(',')?.toSet() ?: order.folded)

    /** Hides every panel, for a clear view of the card. */
    var hidden by mutableStateOf(false)

    /** Which are folded, as text to keep. */
    val saved: String get() = folded.joinToString(",")

    fun isFolded(key: String): Boolean = key in folded

    fun fold(key: String, fold: Boolean) {
        folded = if (fold) folded + key else folded - key
    }
}

/**
 * A column of the editor's panels, [keys] from the top, of those in [panels]. Every panel is as high as what it holds; a
 * column too tall for the window scrolls as one, under a fade with an arrow.
 */
@Composable
internal fun PanelColumn(folds: PanelFolds, keys: List<String>, panels: List<PanelSpec>, gap: Dp, modifier: Modifier = Modifier) {
    ScrollColumn(modifier, kind = ScrollKind.Fade) {
        // The panels draw their borders just outside their bounds, which the scrolling would cut off.
        Column(Modifier.padding(BORDER), verticalArrangement = Arrangement.spacedBy(gap)) {
            for (key in keys) {
                val panel = panels.firstOrNull { it.key == key } ?: continue
                key(key) {
                    Panel(
                        panel.title,
                        Modifier.fillMaxWidth(),
                        panel.icon,
                        folded = folds.isFolded(key),
                        onFold = { folds.fold(key, it) },
                        actions = panel.actions,
                        menu = panel.menu,
                        // The column scrolls, not the panel.
                        scrolls = false,
                    ) {
                        val padding = Ditto.sizes.padding
                        PropertyRows(
                            Modifier.fillMaxWidth().padding(start = padding, end = padding, bottom = padding),
                            content = panel.content,
                        )
                    }
                }
            }
        }
    }
}

private val BORDER = 1.dp
