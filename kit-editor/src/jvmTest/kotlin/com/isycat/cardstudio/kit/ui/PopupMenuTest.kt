package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class PopupMenuTest {
    @Test
    fun `a click just after a menu closes reaches what it's aimed at`() = runComposeUiTest {
        var clicks = 0
        val open = mutableStateOf(true)
        setContent {
            Column {
                Button(onClick = { clicks++ }) { Text("Beside") }
                PopupMenu(expanded = open.value, onDismissRequest = { open.value = false }) {
                    PickerMenuItems(listOf(PickOption("a", "Era")), "a") {}
                }
            }
        }
        waitForIdle()
        // Closed as Escape closes it (its dismiss request), with the clock held, as though no time had passed: a
        // closing menu would still be on screen, fading out.
        mainClock.autoAdvance = false
        open.value = false
        mainClock.advanceTimeByFrame()
        assertEquals(0, onAllNodes(isPopup()).fetchSemanticsNodes().size, "The closed menu is still on screen")
        onNodeWithText("Beside").performClick()
        mainClock.advanceTimeByFrame()
        assertEquals(1, clicks, "The click went to the closing menu")
    }
}
