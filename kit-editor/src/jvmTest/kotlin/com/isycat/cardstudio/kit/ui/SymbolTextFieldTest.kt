package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.text.TextRange
import com.isycat.cardstudio.kit.ui.TestIcons.icons
import com.isycat.cardstudio.kit.ui.TestIcons.markup
import com.isycat.compose.ditto.CaretOffer
import com.isycat.compose.ditto.Suggestion
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SymbolTextFieldTest {
    @Test
    fun `typing a token and moving the caret through it keeps the field whole`() = runSkikoComposeUiTest {
        var text by mutableStateOf("Add ")
        setContent {
            SymbolTextField(text, { text = it }, icons, markup::parse, Modifier.testTag("field"))
        }
        val field = onNode(hasSetTextAction())
        field.performClick()
        field.performTextInputSelection(TextRange(text.length))
        "[g] or [w/u] [tap]".forEach { c ->
            field.performTextInput(c.toString())
            waitForIdle()
        }
        assertEquals("Add [g] or [w/u] [tap]", text)
        // Through the icons and back, one step at a time, then every caret position and selection, as clicks make them.
        repeat(text.length + 2) {
            field.performKeyInput { pressKey(Key.DirectionLeft) }
            waitForIdle()
        }
        repeat(text.length + 2) {
            field.performKeyInput { pressKey(Key.DirectionRight) }
            waitForIdle()
        }
        for (at in 0..text.length) {
            field.performTextInputSelection(TextRange(at))
            waitForIdle()
        }
        for (at in 0 until text.length) {
            field.performTextInputSelection(TextRange(at, text.length))
            waitForIdle()
        }
    }

    @Test
    fun `backspace after an icon removes its whole token`() = runSkikoComposeUiTest {
        var text by mutableStateOf("Pay [P]")
        setContent {
            SymbolTextField(text, { text = it }, icons, markup::parse, Modifier.testTag("field"))
        }
        val field = onNode(hasSetTextAction())
        field.performClick()
        field.performTextInputSelection(TextRange(text.length))
        waitForIdle()
        field.performKeyInput { pressKey(Key.Backspace) }
        waitForIdle()
        assertEquals("Pay ", text)
    }

    @Test
    fun `a suggestion is picked with the arrows and Enter, and Escape closes the list`() = runSkikoComposeUiTest {
        val words = listOf("Goblin", "Golem", "Gorgon")
        var text by mutableStateOf("")
        setContent {
            SymbolTextField(
                text,
                { text = it },
                icons,
                markup::parse,
                Modifier.testTag("field"),
                suggest = { t, caret ->
                    val start = t.lastIndexOf(' ', caret - 1) + 1
                    val word = t.substring(start, caret)
                    if (word.isEmpty()) {
                        emptyList()
                    } else {
                        words.filter { it.startsWith(word) }.map {
                            CaretOffer(
                                Suggestion(it),
                                start until caret,
                                "$it ",
                            )
                        }
                    }
                },
            )
        }
        val field = onNode(hasSetTextAction())
        field.performClick()
        field.performTextInput("Go")
        waitForIdle()
        onNodeWithText("Gorgon").assertExists()
        field.performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionUp)
            pressKey(Key.Enter)
        }
        waitForIdle()
        assertEquals("Golem ", text)
        field.performTextInput("Gor")
        waitForIdle()
        onNodeWithText("Gorgon").assertExists()
        field.performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        onNodeWithText("Gorgon").assertDoesNotExist()
        assertEquals("Golem Gor", text)
    }

    @Test
    fun `several lines keep each letter as it is typed, and take a value set meanwhile`() = runSkikoComposeUiTest {
        var text by mutableStateOf("")
        setContent {
            Column {
                SymbolTextField(text, { text = it }, icons, markup::parse, Modifier.testTag("field"), singleLine = false)
                SymbolTextField("", {}, icons, markup::parse, Modifier.testTag("other"))
            }
        }
        val field = onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("field")))
        field.performClick()
        field.performTextInput("Draw [g]")
        waitForIdle()
        assertEquals("Draw [g]", text)
        // Undone while the keyboard is still in the field: leaving it must not bring the typed text back.
        text = ""
        waitForIdle()
        onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("other"))).performClick()
        waitForIdle()
        assertEquals("", text)
    }

    @Test
    fun `the tokens that have an icon are symbols, and a press on one chooses its name`() {
        val found = inlineSymbols("Pay [P][C] [bla]", icons, markup::parse)
        assertEquals(listOf(4..6, 7..9), found.map { it.range })
        assertEquals(listOf(5..5, 8..8), found.map { it.name })
    }
}
