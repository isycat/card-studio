package com.isycat.cardstudio.kit.desktop

import androidx.compose.runtime.Composable
import com.isycat.cardstudio.generator.Generator
import com.isycat.cardstudio.generator.GeneratorDocument
import com.isycat.cardstudio.generator.GeneratorHost
import com.isycat.cardstudio.plugin.MicroAppDocument
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GeneratorMicroAppTest {
    private open class Fake : Generator {
        override val id = "fake"
        override val title = "Fake"

        @Composable
        override fun Icon() = Unit

        @Composable
        override fun Content(host: GeneratorHost) = Unit
    }

    /** a generator's documents are the app's title bar tabs, each shown and closed through it. */
    @Test
    fun `a generator's documents are the tab's, shown, saved and closed through it`() {
        val calls = mutableListOf<String>()
        val generator =
            object : Fake() {
                override val documents = listOf(GeneratorDocument("a", "charizard"), GeneratorDocument("b", "pikachu", unsaved = true))
                override val frontDocument = "b"

                override fun showDocument(id: String) {
                    calls += "show $id"
                }

                override fun newDocument() {
                    calls += "new"
                }

                override fun closeDocument(id: String) {
                    calls += "close $id"
                }

                override suspend fun saveDocument(id: String): Boolean {
                    calls += "save $id"
                    return true
                }
            }
        val microApp = GeneratorMicroApp(generator)

        assertEquals(listOf("a" to "charizard", "b" to "pikachu"), microApp.documents.map { it.id to it.name })
        assertEquals(listOf(false, true), microApp.documents.map { it.unsaved })
        assertTrue(microApp.documents.all { it.closable })
        assertEquals("b", microApp.frontDocument)
        microApp.showDocument("a")
        assertTrue(runBlocking { microApp.saveDocument("b") })
        microApp.closeDocument("b")
        // picking a plugin's tool on the new tab screen starts a new document in it.
        microApp.newDocument()
        assertEquals(listOf("show a", "save b", "close b", "new"), calls)
    }

    @Test
    fun `a generator with one document at a time has it as its only one, which its tab can't close`() {
        var saved = false
        val generator =
            object : Fake() {
                override val documentName = "charizard"
                override val hasUnsavedChanges = true

                override suspend fun saveChanges(): Boolean {
                    saved = true
                    return true
                }
            }
        val microApp = GeneratorMicroApp(generator)

        val document = microApp.documents.single()
        assertEquals(MicroAppDocument.ONLY to "charizard", document.id to document.name)
        assertTrue(document.unsaved)
        assertFalse(document.closable)
        assertEquals(MicroAppDocument.ONLY, microApp.frontDocument)
        assertTrue(runBlocking { microApp.saveDocument(document.id) })
        assertTrue(saved, "saving its document saves its work")
    }
}
