package com.isycat.cardstudio.kit.ui

/** One part of the card in [PrintLayersGroup]: its [part] id, its [label], the print layers it's on, and whether that differs from its default. */
class PrintLayerRow(val part: String, val label: String, val tags: List<String>, val changed: Boolean)
