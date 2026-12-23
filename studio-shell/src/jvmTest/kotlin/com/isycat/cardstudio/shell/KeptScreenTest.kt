package com.isycat.cardstudio.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class KeptScreenTest {
    /**
     * a tab hidden behind another is kept, so it shows again at once; a field in it mustn't keep
     * the keyboard, or take it while hidden, so keys go to the tab in front.
     */
    @Test
    fun `a hidden screen's field gives up the keyboard and can't take it`() = runComposeUiTest {
        var front by mutableStateOf("a")
        var text by mutableStateOf("")
        var focused = false
        val request = FocusRequester()
        setContent {
            Column {
                KeptScreen(shown = front == "a") {
                    BasicTextField(
                        text,
                        { text = it },
                        Modifier.testTag("a").focusRequester(request).onFocusChanged { focused = it.isFocused },
                    )
                }
                KeptScreen(shown = front == "b") { BasicTextField("", {}, Modifier.testTag("b")) }
            }
        }
        onNodeWithTag("a").performClick()
        waitForIdle()
        assertTrue(focused)

        front = "b"
        waitForIdle()
        assertFalse(focused, "the hidden field gave up the keyboard")
        assertTrue(onAllNodesWithTag("a").fetchSemanticsNodes().isEmpty(), "the hidden field isn't in the semantics tree")
        runOnIdle { request.requestFocus() }
        waitForIdle()
        assertFalse(focused, "the hidden field can't take the keyboard")
        onAllNodes(isRoot())[0].performKeyInput { pressKey(Key.X) }
        assertEquals("", text)

        front = "a"
        waitForIdle()
        runOnIdle { request.requestFocus() }
        waitForIdle()
        assertTrue(focused, "shown again, it takes the keyboard")
    }

    // A screen behind another keeps what it remembers and leaves the semantics tree; one closed while hidden is let go.
    @Test
    fun `a hidden screen keeps its state, and one closed while hidden is disposed`() = runComposeUiTest {
        var selected by mutableStateOf<String?>("a")
        var open by mutableStateOf(setOf("a", "b"))
        val disposed = mutableListOf<String>()
        setContent {
            KeptScreens(selected, open) { k ->
                var clicks by remember { mutableStateOf(0) }
                DisposableEffect(Unit) { onDispose { disposed += k } }
                Text("$k $clicks", Modifier.testTag(k).clickable { clicks++ })
            }
        }
        onNodeWithTag("a").performClick()
        waitForIdle()

        selected = "b"
        waitForIdle()
        assertTrue(onAllNodesWithTag("a").fetchSemanticsNodes().isEmpty(), "the hidden screen isn't in the semantics tree")
        assertEquals(emptyList(), disposed)

        selected = "a"
        waitForIdle()
        assertEquals(1, onAllNodesWithText("a 1").fetchSemanticsNodes().size, "shown again, it remembers its state")

        open = setOf("a")
        waitForIdle()
        assertEquals(listOf("b"), disposed, "b, closed while hidden, is disposed")
    }
}
