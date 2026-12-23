package com.isycat.cardstudio.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.io.Dialogs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class FocusTest {
    /** "Focus in the left pane is very sticky and doesn't clear when I click stuff in sheet". */
    @Test
    fun `clicking the sheet takes focus out of a side panel field`() = runSkikoComposeUiTest(Size(1400f, 900f), Density(1f)) {
        val state = AppState()
        val dialogs = Dialogs(PreferencesConfig(File(Files.createTempDirectory("focus").toFile(), "p.properties"))) { null }
        val actions = testActions(state, dialogs, CoroutineScope(Dispatchers.Unconfined))
        setContent { CardStudioTheme { SheetScreen(actions) } }

        onNodeWithTag("spacing-x").performClick()
        onNodeWithTag("spacing-x").assertIsFocused()
        onNodeWithTag("sheet").performMouseInput { click(topRight + Offset(-80f, 80f)) }
        onNodeWithTag("spacing-x").assertIsNotFocused()
    }

    /** "escape also doesn't clear focus which is weird ... or selection". */
    @Test
    fun `Escape leaves a field without keeping what was typed`() = runSkikoComposeUiTest(Size(1400f, 900f), Density(1f)) {
        val state = AppState()
        val dialogs = Dialogs(PreferencesConfig(File(Files.createTempDirectory("focus").toFile(), "p.properties"))) { null }
        val actions = testActions(state, dialogs, CoroutineScope(Dispatchers.Unconfined))
        setContent { CardStudioTheme { SheetScreen(actions) } }

        onNodeWithTag("spacing-x").performClick()
        onNodeWithTag("spacing-x").performTextReplacement("1+")
        onNodeWithTag("spacing-x").performKeyInput { pressKey(Key.Escape) }
        onNodeWithTag("spacing-x").assertIsNotFocused()
        onNodeWithTag("spacing-x").assertTextContains(state.spacing.xMm.plain())
    }

    /** "We don't have a visible source path for non-pasted layers/cards". */
    @Test
    fun `a selected card shows where its images came from`() = runSkikoComposeUiTest(Size(1400f, 900f), Density(1f)) {
        val state = AppState()
        val dialogs = Dialogs(PreferencesConfig(File(Files.createTempDirectory("sources").toFile(), "p.properties"))) { null }
        val actions = testActions(state, dialogs, CoroutineScope(Dispatchers.Unconfined))
        val file = File(Files.createTempDirectory("art").toFile(), "mega-absol.png")
        state.addCards(listOf(LayerImage(ImageSource.FromFile(file), BufferedImage(200, 280, BufferedImage.TYPE_INT_ARGB))))
        state.toggleSelected(state.cards[0].id)
        setContent { CardStudioTheme { SheetScreen(actions) } }

        onNodeWithText(file.absolutePath).assertIsDisplayed()
    }

    /** "I resized window and now the cards list is empty". */
    @Test
    fun `cards show in the list when they all fit without scrolling`() = runSkikoComposeUiTest(Size(1400f, 900f), Density(1f)) {
        val state = AppState()
        val dialogs = Dialogs(PreferencesConfig(File(Files.createTempDirectory("list").toFile(), "p.properties"))) { null }
        val actions = testActions(state, dialogs, CoroutineScope(Dispatchers.Unconfined))
        state.addCards(listOf(LayerImage(ImageSource.Pasted(), BufferedImage(200, 280, BufferedImage.TYPE_INT_ARGB))))
        setContent { CardStudioTheme { SheetScreen(actions) } }

        onNodeWithText("Card 1").assertIsDisplayed()
    }
}
