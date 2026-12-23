package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TextFieldFocusTest {
    @Test
    fun `a kit text field with focus says so, and stops when it's left`() = runComposeUiTest {
        setContent {
            Column {
                PanelField("Mew", {}, placeholder = "Name")
                Button(onClick = {}) { Text("Elsewhere") }
            }
        }
        waitForIdle()
        // What the browser's paste listener asks before taking a paste for the card.
        assertFalse(TextFieldFocus.held, "Nothing has focus yet")
        onNode(hasSetTextAction()).requestFocus()
        waitForIdle()
        assertTrue(TextFieldFocus.held, "The field has focus")
        onNodeWithText("Elsewhere").performClick()
        onNodeWithText("Elsewhere").requestFocus()
        waitForIdle()
        assertFalse(TextFieldFocus.held, "The field was left")
    }
}
