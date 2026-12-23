package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A picker's menu of its real entries ([PickerMenuItems]), laid out, at one pixel a dp. */
@OptIn(ExperimentalTestApi::class)
class MenuWidthTest {
    // A rarity as long as PTCG's longest and more: wider than Material's menu items let a label be (280 dp, with their
    // padding and tick), narrower than the widest menu.
    private val long = "Special Illustration Rare, Full Art Gold Foil"

    private fun menu(options: List<PickOption<String>>, test: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(density = Density(1f)) {
            setContent {
                Box {
                    DropdownMenu(expanded = true, onDismissRequest = {}, modifier = Modifier.pickerMenu(NARROW).testTag(MENU)) {
                        PickerMenuItems(options, options.first().value) {}
                    }
                }
            }
            waitForIdle()
            test()
        }

    // How [text] was laid out where it's drawn.
    private fun SkikoComposeUiTest.layoutOf(text: String): TextLayoutResult {
        val node = onNodeWithText(text).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    // Cut (or ended with an ellipsis): the whole text on one line is wider than it's laid out. The layout's own overflow
    // says so of any text narrower than the room it's given too.
    private val TextLayoutResult.isCut: Boolean get() = multiParagraph.maxIntrinsicWidth > size.width + 0.5f

    @Test
    fun `a long choice that fits the widest menu is shown whole`() = menu(listOf("Common", long).map { PickOption(it, it) }) {
        assertFalse(layoutOf(long).isCut, "\"$long\" is cut")
        assertTrue(onNodeWithTag(MENU).fetchSemanticsNode().size.width > MATERIAL_ITEM_MAX, "The menu isn't wider than Material's items")
    }

    @Test
    fun `a choice too long for the widest menu is cut at the panel's width`() = menu(listOf(PickOption("x", TOO_LONG))) {
        // Cut at the widest menu, where its text ends with an ellipsis (TextOverflow.Ellipsis; this backend's text
        // layout doesn't say which lines it ellipsized).
        assertTrue(layoutOf(TOO_LONG).isCut, "The label isn't cut at the widest menu")
        assertEquals(MenuMaxWidth.value.toInt(), onNodeWithTag(MENU).fetchSemanticsNode().size.width)
    }

    @Test
    fun `a choice's line under its name is shown whole too`() = menu(listOf(PickOption("over-border", "Over the border", BORDER))) {
        // PTCG's placement "Over the border", whose line was cut in the web app.
        assertFalse(layoutOf(BORDER).isCut, "\"$BORDER\" is cut")
    }

    @Test
    fun `a menu of short choices keeps its least width`() = menu(listOf(PickOption("a", "A"))) {
        assertEquals(NARROW.value.toInt(), onNodeWithTag(MENU).fetchSemanticsNode().size.width)
    }

    private companion object {
        val NARROW = 100.dp
        const val MENU = "menu"
        const val MATERIAL_ITEM_MAX = 280
        val TOO_LONG = "A very long choice ".repeat(6)
        const val BORDER = "Over the outer border too, under the name bar, text box and footer"
    }
}
