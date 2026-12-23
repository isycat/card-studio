package com.isycat.cardstudio.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.plugin.MicroApp
import com.isycat.cardstudio.plugin.MicroAppDocument
import com.isycat.cardstudio.plugin.MicroAppHost
import com.isycat.cardstudio.plugin.UndoHistory
import com.isycat.cardstudio.plugins.PluginManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A plugin's document as a tab of the editor host: its title, unsaved state, undo and closing follow the plugin's own. */
@OptIn(ExperimentalCoroutinesApi::class)
class PluginDocumentTest {
    private val dir = Files.createTempDirectory("plugin-document").toFile()
    private val services = StudioServices(
        PreferencesConfig(File(dir, "preferences.properties")),
        PluginManager(File(dir, "plugins")),
        CoroutineScope(Dispatchers.Unconfined),
    )

    private class Fake : MicroApp {
        override val id = "com.example.fake"
        override val title = "Fake"
        var open by mutableStateOf(listOf(MicroAppDocument("a", "Card A", unsaved = false)))
        val closed = mutableListOf<String>()
        val saved = mutableListOf<String>()
        var depth by mutableIntStateOf(0)
        var undone = 0
        var redone = 0

        override val documents get() = open

        override val history = object : UndoHistory {
            override val canUndo get() = depth > 0
            override val canRedo get() = redone < undone
            override val undoDepth get() = depth
            override val undoName get() = "Change name $depth".takeIf { depth > 0 }

            override fun undo() {
                depth--
                undone++
            }

            override fun redo() {
                depth++
                redone++
            }
        }

        override fun closeDocument(id: String) {
            closed += id
            open = open.filter { it.id != id }
        }

        override suspend fun saveDocument(id: String): Boolean = saved.add(id)

        @Composable
        override fun Icon() = Unit

        @Composable
        override fun Content(host: MicroAppHost) = Unit
    }

    @Test
    fun `the tab takes its title and unsaved state from the plugin's document`() {
        val app = Fake()
        val document = PluginDocument(services, app, "a")
        assertEquals("Card A", document.title)
        assertFalse(document.dirty)

        app.open = listOf(MicroAppDocument("a", "Renamed", unsaved = true))
        assertEquals("Renamed", document.title)
        assertTrue(document.dirty)
    }

    @Test
    fun `closing the tab closes the plugin's document and saving asks the plugin`() = runTest {
        val app = Fake()
        val document = PluginDocument(services, app, "a")
        document.saveAndWait()
        assertEquals(listOf("a"), app.saved)

        document.close()
        assertEquals(listOf("a"), app.closed)
        assertTrue(app.documents.isEmpty())
    }

    @Test
    fun `each step the plugin's history gains is a step of the host's undo, which goes through the plugin`() =
        runTest(UnconfinedTestDispatcher()) {
            val app = Fake()
            val document = PluginDocument(services, app, "a")
            val following = launch { document.followHistory() }

            app.depth = 1
            Snapshot.sendApplyNotifications()
            app.depth = 2
            Snapshot.sendApplyNotifications()
            assertTrue(document.undo.canUndo)
            assertEquals(listOf("Change name 1", "Change name 2"), document.undo.history.map { it.name }, "the plugin's step names")

            document.undo.undo()
            assertEquals(1, app.depth)
            assertEquals(1, app.undone)
            document.undo.undo()
            assertEquals(0, app.depth)
            assertFalse(document.undo.canUndo)

            document.undo.redo()
            assertEquals(1, app.depth, "redo goes through the plugin and adds no step of its own")
            assertEquals(1, app.redone)

            app.depth = 0
            Snapshot.sendApplyNotifications()
            assertFalse(document.undo.canUndo, "a history that starts over clears the host's")
            following.cancel()
        }
}
