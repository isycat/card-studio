package com.isycat.cardstudio.kit.ui

import androidx.compose.runtime.Immutable

/**
 * What the card preview shows: the whole [card], and the print [layers] (by tag) drawn over it in their stacking order,
 * bottom first. By default the card alone.
 */
@Immutable
data class ShownLayers(val card: Boolean = true, val layers: Set<String> = emptySet()) {
    /** Shows or hides the whole card. */
    fun toggledCard(): ShownLayers = copy(card = !card)

    /** Shows or hides the layer [tag]. */
    fun toggled(tag: String): ShownLayers = copy(layers = if (tag in layers) layers - tag else layers + tag)

    /** These, without the layers that aren't in [order] (the card's layers). */
    fun within(order: List<String>): ShownLayers =
        if (layers.all { it in order }) this else copy(layers = layers.filterTo(mutableSetOf()) { it in order })

    /** The shown layers of [order] (the card's layers, bottom first), in that order. */
    fun shownOf(order: List<String>): List<String> = order.filter { it in layers }

    /** Whether nothing but the whole card is shown. */
    val cardOnly: Boolean get() = card && layers.isEmpty()

    /** What the menu's button says: the names of what's shown, card first, or "None". */
    fun summary(order: List<String>): String =
        (listOfNotNull(CARD_ENTRY.takeIf { card }) + shownOf(order)).joinToString(", ").ifEmpty { NOTHING_SHOWN }
}

/** What the layer menu's button says when nothing is shown: short, so it isn't cut. */
internal const val NOTHING_SHOWN = "None"

/** The name of the layer menu's entry for the whole card. */
internal const val CARD_ENTRY = "Card"
