package com.isycat.cardstudio.kit.ui

import com.isycat.cardstudio.kit.testing.ownParts
import kotlin.test.Test
import kotlin.test.assertEquals

/** Panels, menus and popups are the shared toolkit's: a source that draws one itself fails here. The small panel over the card is its Panel. */
class SharedPartsTest {
    @Test
    fun `no panel, heading, menu or popup of our own`() = assertEquals(emptyList(), ownParts(setOf("PreviewEdit.kt: Panel")))
}
