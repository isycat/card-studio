package com.isycat.cardstudio.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.assertAll
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.Spacing
import com.isycat.cardstudio.core.SpacingMode
import com.isycat.cardstudio.io.Dialogs
import com.isycat.cardstudio.io.ProjectIo
import com.isycat.cardstudio.plugin.ButtonPriority
import com.isycat.cardstudio.plugin.ExportHost
import com.isycat.cardstudio.plugin.Exporter
import com.isycat.cardstudio.plugin.MicroApp
import com.isycat.cardstudio.plugin.MicroAppDocument
import com.isycat.cardstudio.plugin.MicroAppHost
import com.isycat.cardstudio.plugin.PluginCard
import com.isycat.cardstudio.plugin.PluginLayer
import com.isycat.compose.ui.TitleBarTags
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ActionsTest {
    private val state = AppState()
    private val prefs = PreferencesConfig(File(Files.createTempDirectory("prefs").toFile(), "preferences.properties"))
    private val actions = testActions(state, Dialogs(prefs) { null }, CoroutineScope(Dispatchers.Unconfined))

    private fun addCard(to: AppState = state) =
        to.addCards(listOf(LayerImage(ImageSource.Pasted(), BufferedImage(20, 28, BufferedImage.TYPE_INT_ARGB))))

    @Test
    fun `pressing export again while one is going does nothing`() {
        addCard()
        val held = HeldDispatcher()
        val actions = testActions(state, Dialogs(prefs) { null }, CoroutineScope(held))

        actions.exportAll()
        assertTrue(actions.exporting, "exporting from the press, before the folder is even picked")
        actions.exportAll()
        actions.export(state.usedTags.first())
        assertEquals(1, held.queued.size, "only the first press starts an export")
    }

    @Test
    fun `copied cards paste as new cards after the selection, and are selected`() {
        repeat(3) { addCard() }
        val (first, second, third) = state.cards
        state.toggleSelected(first.id)

        actions.copySelected()
        actions.paste()

        assertEquals(4, state.cards.size)
        val pasted = state.cards[1]
        assertEquals(listOf(first.id, pasted.id, second.id, third.id), state.cards.map { it.id })
        assertEquals(first.layers, pasted.layers)
        assertEquals(setOf(pasted.id), state.selected)

        actions.paste()
        assertEquals(5, state.cards.size, "pasting again adds another copy, after the last one")
        assertEquals(state.cards[2].id, state.selected.single())

        state.undo()
        assertEquals(4, state.cards.size, "a paste undoes in one step")
    }

    @Test
    fun `cut cards are removed, and paste back`() {
        repeat(2) { addCard() }
        val first = state.cards.first()
        state.toggleSelected(first.id)

        actions.cutSelected()
        assertEquals(1, state.cards.size)

        actions.paste()
        assertEquals(2, state.cards.size)
        assertEquals(first.layers, state.cards.last().layers)
    }

    @Test
    fun `pasted cards bring tags this project doesn't have`() {
        addCard()
        val card = state.cards.single()
        val foil = state.createTag("Gold foil")!!
        state.addLayer(card.id, LayerImage(ImageSource.Pasted(), BufferedImage(20, 28, BufferedImage.TYPE_INT_ARGB)))
        state.setTag(card.id, 1, foil)
        state.selectAll()
        actions.copySelected()

        state.newProject()
        actions.paste()

        assertEquals(listOf("Gold foil"), state.customTags.map { it.name })
        assertEquals(state.customTags.single(), state.cards.single().layers[1].tag)
    }

    private class Fake(override val id: String, override val label: String, override val buttonPriority: Double) : Exporter {
        var runs = 0

        @Composable
        override fun Icon() = Unit

        override suspend fun export(host: ExportHost) {
            runs++
        }
    }

    @Test
    fun `the export button goes to the highest priorities, split when they're within 1`() {
        val eufy = Fake("eufy", "Export to eufyMake", ButtonPriority.HIGH)
        val other = Fake("other", "Another export", ButtonPriority.HIGH + 0.5)
        val low = Fake("low", "Card list", ButtonPriority.LOW)
        val all = listOf(eufy, other, low)
        assertEquals(listOf(other, eufy), buttonExporters(all) { it.buttonPriority })
        assertEquals(listOf(eufy), buttonExporters(listOf(eufy, low)) { it.buttonPriority })
        val tied = Fake("tied", "A tie", ButtonPriority.HIGH)
        assertEquals(listOf(tied, eufy), buttonExporters(listOf(eufy, tied)) { it.buttonPriority }, "a tie goes by name")

        var saved: Map<String, Double>? = null
        val priorities = ExportPriorities { saved = it }
        val actions = testActions(state, Dialogs(prefs) { null }, CoroutineScope(Dispatchers.Unconfined), priorities = priorities)
        assertEquals(listOf(PngExport.ID), actions.buttonExporters.map { it.id })
        val png = actions.exporters.single()
        priorities.set(png, ButtonPriority.NORMAL)
        assertNull(saved, "setting the export's own priority stores nothing")
        priorities.set(png, -5.0)
        assertEquals(mapOf(PngExport.ID to -5.0), saved)
        priorities.set(png, null)
        assertEquals(emptyMap(), saved)
    }

    @Test
    fun `preferences aren't written until something changes`() {
        val file = File(Files.createTempDirectory("prefs").toFile(), "preferences.properties")
        val prefs = PreferencesConfig(file)
        prefs.exportPriorities = emptyMap()
        prefs.disabledPlugins = emptyMap()
        assertFalse(file.exists())
        prefs.exportPriorities = mapOf("eufy" to 50.5)
        assertEquals(mapOf("eufy" to 50.5), PreferencesConfig(file).exportPriorities)
    }
}
