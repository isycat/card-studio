package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import com.isycat.cardstudio.kit.editor.TestParts
import com.isycat.compose.ditto.Text
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PartFieldsTest {
    private val document = testDocument()
    private val fields = PartFields(document, TestParts)

    /** the card plugins find a part's field through the kit. */
    @Test
    fun `a composed field is found and shown, and a part with no field is not`() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalPartFields provides fields) {
                Column { Text("Name", Modifier.partField("name")) }
            }
        }
        waitForIdle()
        assertTrue(fields.has("name"))
        assertTrue(runOnIdle { runBlocking { fields.show("name", focus = false) } })
        assertFalse(fields.has("hp"))
        assertFalse(runBlocking { fields.show("hp", focus = false) })
    }

    /**
     * every keystroke recomposed every field in the panels, as a field's modifier was a new one each
     * time. It's the same one while the field is, so an unchanged field skips recomposing.
     */
    @Test
    fun `a field's modifier is the same one each time its panel recomposes`() = runComposeUiTest {
        val text = mutableStateOf("Pikachu")
        val modifiers = mutableListOf<Modifier>()
        setContent {
            CompositionLocalProvider(LocalPartFields provides fields) {
                // Read here, as a panel reads the card, so each change recomposes this and gives the field again.
                val shown = text.value
                modifiers += Modifier.partField("name")
                Text(shown)
            }
        }
        waitForIdle()
        text.value = "Raichu"
        waitForIdle()
        assertEquals(2, modifiers.size)
        assertEquals(modifiers[0], modifiers[1])
    }
}
