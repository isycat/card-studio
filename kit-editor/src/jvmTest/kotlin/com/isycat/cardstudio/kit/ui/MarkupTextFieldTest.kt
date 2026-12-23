package com.isycat.cardstudio.kit.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.isycat.cardstudio.kit.ui.TestIcons.icons
import com.isycat.cardstudio.kit.ui.TestIcons.markup
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class MarkupTextFieldTest {
    @Test
    fun `typing a token and moving the caret through it keeps the field whole`() = runSkikoComposeUiTest {
        var text by mutableStateOf("Add ")
        setContent {
            MaterialTheme { MarkupTextField(text, { text = it }, icons, markup::parse, Modifier.testTag("field")) }
        }
        val field = onNodeWithTag("field")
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
            MaterialTheme { MarkupTextField(text, { text = it }, icons, markup::parse, Modifier.testTag("field")) }
        }
        val field = onNodeWithTag("field")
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
            MaterialTheme {
                MarkupTextField(
                    text,
                    { text = it },
                    icons,
                    markup::parse,
                    Modifier.testTag("field"),
                    suggest = { t, caret ->
                        val start = t.lastIndexOf(' ', caret - 1) + 1
                        val word = t.substring(start, caret)
                        if (word.isEmpty()) emptyList() else words.filter { it.startsWith(word) }.map { Suggestion(it, start until caret) }
                    },
                )
            }
        }
        val field = onNodeWithTag("field")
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
    fun `an icon's fillers take no room`() = runSkikoComposeUiTest {
        var widths = emptyList<Float>()
        setContent {
            val measurer = rememberTextMeasurer()
            val style = MaterialTheme.typography.bodyMedium
            widths =
                listOf("Add [g] x", "Add [2][g] x").flatMap { text ->
                    val shown = IconLayout(text, null, icons, markup::parse).annotated(18.sp, Color.Red)
                    val plain = shown.text.replace(IconLayout.FILLER.toString(), "")
                    val withoutFillers = buildAnnotatedString {
                        var at = 0
                        shown.spanStyles.sortedBy { it.start }.forEach { span ->
                            if (span.item.color == Color.Transparent && span.item.fontSize == TextUnit.Unspecified) return@forEach
                            append(shown.text.substring(at, span.start).replace(IconLayout.FILLER.toString(), ""))
                            withStyle(span.item) { append(shown.text.substring(span.start, span.end)) }
                            at = span.end
                        }
                        append(shown.text.substring(at).replace(IconLayout.FILLER.toString(), ""))
                    }
                    check(withoutFillers.text == plain)
                    listOf(shown, withoutFillers).map { measurer.measure(it, style).size.width.toFloat() }
                }
        }
        waitForIdle()
        assertEquals(widths[0], widths[1])
        assertEquals(widths[2], widths[3])
    }
}
