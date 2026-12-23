package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class GroupTitleTest {
    @Test
    fun `a group shown under a heading that names it leaves its own heading out`() = runComposeUiTest {
        // As an editor on the card shows the Misc panel's group for a modal card's tab, which has its own heading.
        setContent {
            CompositionLocalProvider(LocalHeading provides "Other face's tab") {
                Column {
                    GroupTitle("Other face's tab")
                    GroupTitle("Left side")
                }
            }
        }
        assertEquals(0, onAllNodesWithText("Other face's tab").fetchSemanticsNodes().size)
        assertEquals(1, onAllNodesWithText("Left side").fetchSemanticsNodes().size)
    }

    @Test
    fun `a group in the panels keeps its heading`() = runComposeUiTest {
        setContent { GroupTitle("Other face's tab") }
        assertEquals(1, onAllNodesWithText("Other face's tab").fetchSemanticsNodes().size)
    }
}
