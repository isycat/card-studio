package com.isycat.cardstudio.host

import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.plugins.PluginManager
import com.isycat.editormodule.extension.DocumentContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import toolkit.files.systemFiles
import java.awt.image.BufferedImage
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A print sheet as a document of the editor host: saving, reopening, undo, dirty state and recovery. */
class SheetDocumentTest {
    private val dir = Files.createTempDirectory("sheet-document").toFile()
    private val services = StudioServices(
        PreferencesConfig(File(dir, "preferences.properties")),
        PluginManager(File(dir, "plugins")),
        CoroutineScope(Dispatchers.Unconfined),
    )
    private val type = SheetType(services)

    // Only what the sheet reads from a context: it keeps the reference, and the tests call nothing on it.
    private val context = Proxy.newProxyInstance(
        DocumentContext::class.java.classLoader,
        arrayOf(DocumentContext::class.java),
    ) { _, method, _ -> error("The sheet used ${method.name} of the context") } as DocumentContext

    private fun card() = LayerImage(ImageSource.Pasted(), BufferedImage(20, 28, BufferedImage.TYPE_INT_ARGB))

    private fun save(document: SheetDocument, to: File) = runBlocking {
        val path = FilePath.of(to.absolutePath)
        document.snapshot().let {
            it.write(systemFiles, path)
            it.savedAs(path)
        }
    }

    @Test
    fun `a new sheet is untitled and clean, and a saved one reopens with its cards`() = runBlocking {
        val sheet = type.new(context) as SheetDocument
        assertTrue(sheet.untitled)
        assertFalse(sheet.dirty)

        sheet.state.addCards(listOf(card(), card(), card()))
        assertTrue(sheet.dirty)

        val file = File(dir, "plan.cshproj")
        save(sheet, file)
        assertTrue(file.isFile)
        assertFalse(sheet.dirty, "saved")
        assertFalse(sheet.untitled)

        val reopened = type.open(context, FilePath.of(file.absolutePath)) as SheetDocument
        assertEquals(3, reopened.state.cards.size)
        assertEquals(sheet.state.frame, reopened.state.frame)
        assertEquals(sheet.state.spacing, reopened.state.spacing)
        assertFalse(reopened.dirty)
        assertEquals("plan", reopened.title)
    }

    @Test
    fun `the host's undo and redo go through the sheet's history`() {
        val sheet = type.new(context) as SheetDocument
        assertFalse(sheet.undo.canUndo)

        sheet.state.addCards(listOf(card()))
        sheet.state.addCards(listOf(card()))
        assertEquals(2, sheet.state.cards.size)
        assertTrue(sheet.undo.canUndo)

        sheet.undo.undo()
        assertEquals(1, sheet.state.cards.size)
        sheet.undo.undo()
        assertEquals(0, sheet.state.cards.size)
        assertFalse(sheet.undo.canUndo)

        sheet.undo.redo()
        sheet.undo.redo()
        assertEquals(2, sheet.state.cards.size)
    }

    @Test
    fun `the host's undo shows the sheet's step names`() {
        val sheet = type.new(context) as SheetDocument
        sheet.state.addCards(listOf(card(), card()))
        sheet.state.removeCards(setOf(sheet.state.cards.first().id))
        assertEquals(listOf("Add cards", "Remove card"), sheet.undo.history.map { it.name })
        sheet.undo.undo()
        assertEquals(listOf("Remove card"), sheet.undo.future.map { it.name })
    }

    @Test
    fun `a recovered sheet has the cards of the copy and counts as unsaved`() = runBlocking {
        val sheet = type.new(context) as SheetDocument
        sheet.state.addCards(listOf(card(), card()))
        val copy = File(dir, "copy.cshproj")
        save(sheet, copy)

        val recovered = type.recover(context, FilePath.of(copy.absolutePath), null) as SheetDocument
        assertEquals(2, recovered.state.cards.size)
        assertTrue(recovered.dirty, "its changes were never saved")
    }

    @Test
    fun `a sheet saved to a new name starts a new history`() {
        val sheet = type.new(context) as SheetDocument
        sheet.state.addCards(listOf(card()))
        save(sheet, File(dir, "one.cshproj"))
        sheet.state.addCards(listOf(card()))
        assertTrue(sheet.dirty)
        sheet.undo.undo()
        assertEquals(1, sheet.state.cards.size)
        assertFalse(sheet.dirty, "back at the saved state")
    }
}
