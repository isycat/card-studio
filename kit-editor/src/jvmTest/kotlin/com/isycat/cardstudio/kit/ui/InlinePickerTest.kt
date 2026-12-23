package com.isycat.cardstudio.kit.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isPopup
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
import kotlin.test.Test
import kotlin.test.assertEquals

/** A [MarkupTextField] with its picker laid out under it (pickerInline), as a cost is edited on the card. */
@OptIn(ExperimentalTestApi::class)
class InlinePickerTest {
    private val picker = SymbolPicker("Insert a symbol", Icons.Default.Add) { onPick ->
        SymbolMenu(200.dp) {
            MenuGroup("Symbols") {
                MenuLetter("G", "Green") { onPick("[g]") }
                MenuLetter("P", "Phyrexian") { onPick("[P]") }
            }
        }
    }

    @Test
    fun `the picker is shown under the field and puts symbols in at the caret`() = runSkikoComposeUiTest {
        var text by mutableStateOf("[g]")
        setContent {
            MaterialTheme { MarkupTextField(text, { text = it }, icons, markup::parse, picker = picker, pickerInline = true) }
        }
        onNodeWithTag(INLINE_PICKER_TAG).assertExists()
        // No button: the menu is already there.
        onNodeWithContentDescription("Insert a symbol").assertDoesNotExist()
        val field = onNode(hasSetTextAction())
        field.performClick()
        field.performTextInputSelection(TextRange(0))
        waitForIdle()
        onNodeWithText("P").performClick()
        waitForIdle()
        assertEquals("[P][g]", text)
        assertEquals(0, onAllNodes(isPopup()).fetchSemanticsNodes().size, "A menu opened")
        // The caret is back in the field, after what was put in, so a second pick follows the first.
        onNode(hasSetTextAction() and isFocused()).assertExists()
        onNodeWithText("G").performClick()
        waitForIdle()
        assertEquals("[P][g][g]", text)
    }

    @Test
    fun `without pickerInline the picker is a button`() = runSkikoComposeUiTest {
        setContent { MaterialTheme { MarkupTextField("", {}, icons, markup::parse, Modifier, picker = picker) } }
        onNodeWithTag(INLINE_PICKER_TAG).assertDoesNotExist()
        onNodeWithContentDescription("Insert a symbol").assertExists()
    }
}
