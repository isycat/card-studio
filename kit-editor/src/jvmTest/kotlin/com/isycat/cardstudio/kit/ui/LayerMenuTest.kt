package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import com.isycat.cardstudio.kit.editor.testSession
import kotlin.test.Test
import kotlin.test.assertEquals

/** The view's layer menu: a chip that opens a menu of the card and its print layers, each shown on its own. */
@OptIn(ExperimentalTestApi::class)
class LayerMenuTest {
    private val layers = listOf("White", "Color", "Foil")

    @Test
    fun `entries toggle on their own, and the chip says what shows`() = runSkikoComposeUiTest {
        val session = testSession()
        setContent { CardChips(session, layers) }
        onNodeWithText("Card").performClick()
        waitForIdle()
        onNodeWithText("White layer").performClick()
        waitForIdle()
        assertEquals(ShownLayers(card = true, layers = setOf("White")), session.editor.shownLayers)
        onNodeWithText("Card, White").assertExists()
    }

    @Test
    fun `the button names what's shown, bottom first, card first`() {
        assertEquals("Card", ShownLayers().summary(layers))
        assertEquals("Card, White, Foil", ShownLayers(layers = setOf("Foil", "White")).summary(layers))
        assertEquals("Color", ShownLayers(card = false, layers = setOf("Color")).summary(layers))
        assertEquals("None", ShownLayers(card = false).summary(layers))
    }

    @Test
    fun `layers the card no longer has are dropped`() {
        assertEquals(ShownLayers(layers = setOf("White")), ShownLayers(layers = setOf("White", "Spot")).within(layers))
    }
}
