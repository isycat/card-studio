package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The preview's layer menu ([LayerMenu]): one button that opens a menu of layers, each toggled on its own. */
@OptIn(ExperimentalTestApi::class)
class LayerMenuTest {
    private val layers = listOf("White", "Color", "Foil")

    @Test
    fun `entries toggle on their own and the menu stays open`() = runSkikoComposeUiTest(density = Density(1f)) {
        var shown by mutableStateOf(ShownLayers())
        setContent { LayerMenu(layers, shown, onChange = { shown = it }) }
        onNodeWithText("Card").assertExists()
        onNodeWithTag(LAYER_MENU_TAG).performClick()
        onNodeWithTag("${LAYER_ENTRY_TAG}Card").assertIsOn()
        onNodeWithTag("${LAYER_ENTRY_TAG}White layer").assertIsOff().performClick()
        assertEquals(ShownLayers(card = true, layers = setOf("White")), shown)
        onNodeWithTag("${LAYER_ENTRY_TAG}Card").performClick()
        assertEquals(ShownLayers(card = false, layers = setOf("White")), shown)
        onNodeWithTag("${LAYER_ENTRY_TAG}Color layer").performClick()
        assertEquals(1, onAllNodes(isPopup()).fetchSemanticsNodes().size, "The menu closed after a toggle")
        onNodeWithTag("${LAYER_ENTRY_TAG}White layer").assertIsOn()
        onNodeWithTag("${LAYER_ENTRY_TAG}Color layer").assertIsOn()
        onNodeWithTag("${LAYER_ENTRY_TAG}Card").assertIsOff()
    }

    @Test
    fun `the choice is kept when the preview is built again`() = runSkikoComposeUiTest(density = Density(1f)) {
        // As CardPreviewPane does: the choice lives in the document, and a change of layout builds the menu again.
        val document = testDocument()
        var narrow by mutableStateOf(false)
        setContent {
            key(narrow) { LayerMenu(layers, document.shownLayers.within(layers), onChange = { document.shownLayers = it }) }
        }
        onNodeWithTag(LAYER_MENU_TAG).performClick()
        onNodeWithTag("${LAYER_ENTRY_TAG}Card").performClick()
        onNodeWithTag("${LAYER_ENTRY_TAG}White layer").performClick()
        narrow = true
        waitForIdle()
        onNodeWithText("White").assertExists()
        onNodeWithTag(LAYER_MENU_TAG).performClick()
        onNodeWithTag("${LAYER_ENTRY_TAG}Card").assertIsOff()
        onNodeWithTag("${LAYER_ENTRY_TAG}White layer").assertIsOn()
        onNodeWithTag("${LAYER_ENTRY_TAG}White layer").performClick()
        onNodeWithText("None").assertExists()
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

    @Test
    fun `the layer menu and the file menu fit side by side at phone width`() = runSkikoComposeUiTest(density = Density(1f)) {
        setContent {
            Box(Modifier.width(PHONE)) {
                PreviewTopBar(
                    chips = { LayerMenu(layers, ShownLayers(layers = layers.toSet()), onChange = {}) },
                    menu = { CardFileMenu("Untitled card", dirty = true, busy = null, items = emptyList()) },
                    modifier = Modifier.testTag(BAR),
                )
            }
        }
        val bar = onNodeWithTag(BAR).fetchSemanticsNode()
        val button = onNodeWithTag(LAYER_MENU_TAG).fetchSemanticsNode()
        // One row: the layer menu sits beside the file menu, not under it, and keeps inside the bar.
        assertEquals(bar.boundsInRoot.top + EDGE, button.boundsInRoot.top, "The layer menu went under the file menu")
        assertTrue(button.boundsInRoot.right <= bar.boundsInRoot.right, "The layer menu runs past the bar")
    }

    private companion object {
        val PHONE = 360.dp
        const val BAR = "bar"
        const val EDGE = 12f
    }
}
