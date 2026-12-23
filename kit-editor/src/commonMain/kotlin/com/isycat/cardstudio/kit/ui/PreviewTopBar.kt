package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/**
 * The controls floating over the top of a card preview: the [chips] that pick which layer it shows, at its top left, and
 * the card's file [menu] at its top right. Where they don't fit side by side (a phone), the menu keeps its corner and the
 * chips go under it, wrapping as they need.
 */
@Composable
fun PreviewTopBar(chips: @Composable () -> Unit, menu: @Composable () -> Unit, modifier: Modifier = Modifier) {
    Layout(
        contents = listOf(
            {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap), verticalArrangement = Arrangement.spacedBy(Gap)) { chips() }
            },
            menu,
        ),
        modifier = modifier.fillMaxWidth().padding(Edge),
    ) { (chipsPart, menuPart), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val fileMenu = menuPart.single().measure(loose)
        val layers = chipsPart.single().measure(Constraints(maxWidth = constraints.maxWidth))
        val fits = layers.width + Gap.roundToPx() + fileMenu.width <= constraints.maxWidth
        val chipsTop = if (fits) 0 else fileMenu.height + Gap.roundToPx()
        layout(constraints.maxWidth, maxOf(fileMenu.height, chipsTop + layers.height)) {
            layers.place(0, chipsTop)
            fileMenu.place(constraints.maxWidth - fileMenu.width, 0)
        }
    }
}

private val Edge = 12.dp
private val Gap = 8.dp
