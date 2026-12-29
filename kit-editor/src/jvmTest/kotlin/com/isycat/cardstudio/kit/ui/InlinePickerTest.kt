package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.ui.TestIcons.icons
import com.isycat.cardstudio.kit.ui.TestIcons.markup
import com.isycat.compose.ditto.PickGroup
import kotlin.test.Test
import kotlin.test.assertEquals

/** A [SymbolTextField] with its picker laid out under it (pickerInline), as a cost is edited on the card. */
@OptIn(ExperimentalTestApi::class)
class InlinePickerTest {
    private val picker = SymbolPicker("Insert a symbol") {
        listOf(PickGroup("Symbols", listOf(letterPick("[g]", "Green", "Green mana"), letterPick("[P]", "Phyrexian", "Phyrexian mana"))))
    }

    @Test
    fun `the picker is shown under the field and puts symbols in at the caret`() = runSkikoComposeUiTest {
        var text by mutableStateOf("[g]")
        setContent {
            SymbolTextField(text, { text = it }, icons, markup::parse, picker = picker, pickerInline = true)
        }
        onNodeWithTag(INLINE_PICKER_TAG).assertExists()
        // No button: the menu is already there.
        onNodeWithContentDescription("Insert a symbol").assertDoesNotExist()
        val field = onAllNodes(hasSetTextAction()).onFirst()
        field.performClick()
        field.performTextInputSelection(TextRange(0))
        waitForIdle()
        onNodeWithText("Phyrexian").performClick()
        waitForIdle()
        assertEquals("[P][g]", text)
        assertEquals(0, onAllNodes(isPopup()).fetchSemanticsNodes().size, "A menu opened")
        // The caret is back in the field, after what was put in, so a second pick follows the first.
        onNode(hasSetTextAction() and isFocused()).assertExists()
        onNodeWithText("Green").performClick()
        waitForIdle()
        assertEquals("[P][g][g]", text)
    }

    @Test
    fun `without pickerInline the picker is a button`() = runSkikoComposeUiTest {
        setContent { SymbolTextField("", {}, icons, markup::parse, Modifier, picker = picker) }
        onNodeWithTag(INLINE_PICKER_TAG).assertDoesNotExist()
        onNodeWithContentDescription("Insert a symbol").assertExists()
    }

    @Test
    fun `symbols that a narrow field has no room for are left out`() = runSkikoComposeUiTest {
        var width by mutableStateOf(200.dp)
        setContent { SymbolTextField("[g][P][g] and [P]", {}, icons, markup::parse, Modifier.width(width)) }
        for (wide in 120 downTo 10 step 10) {
            width = wide.dp
            waitForIdle()
            captureToImage()
        }
    }

    @Test
    fun `the button opens the symbols, and one picked goes in at the caret`() = runSkikoComposeUiTest {
        var text by mutableStateOf("ab")
        setContent { SymbolTextField(text, { text = it }, icons, markup::parse, picker = picker) }
        val field = onNode(hasSetTextAction())
        field.performClick()
        field.performTextInputSelection(TextRange(1))
        waitForIdle()
        onNodeWithContentDescription("Insert a symbol").performClick()
        waitForIdle()
        onNodeWithText("Phyrexian").performClick()
        waitForIdle()
        assertEquals("a[P]b", text)
        assertEquals(0, onAllNodes(isPopup()).fetchSemanticsNodes().size, "The symbols stayed open")
        onNode(hasSetTextAction() and isFocused()).assertExists()
    }
}
