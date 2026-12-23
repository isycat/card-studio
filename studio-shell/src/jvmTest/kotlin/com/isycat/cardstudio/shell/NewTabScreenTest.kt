package com.isycat.cardstudio.shell

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class NewTabScreenTest {
    @Test
    fun `Open project is offered when there's a way to open one`() = runComposeUiTest {
        var opened = false
        setContent { ShellTheme { NewTabScreen(emptyList(), onOpen = { opened = true }) } }
        onNodeWithText("Open project…").performClick()
        assertTrue(opened)
    }

    @Test
    fun `no Open project without a way to open one`() = runComposeUiTest {
        setContent { ShellTheme { NewTabScreen(emptyList(), onOpen = null) } }
        onNodeWithText("New tab").assertExists()
        onNodeWithText("Open project…").assertDoesNotExist()
    }
}
