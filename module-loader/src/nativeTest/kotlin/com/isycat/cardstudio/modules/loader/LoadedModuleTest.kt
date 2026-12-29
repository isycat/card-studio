package com.isycat.cardstudio.modules.loader

import com.isycat.cardstudio.modules.CardPicturesCodec
import com.isycat.cardstudio.modules.CardProgramCodec
import com.isycat.cardstudio.modules.Link
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.extension.saveToItsFile
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import toolkit.files.FilePath
import toolkit.files.programDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** A module at the other end of a [Link], as the program has it: only messages go between the two. Views are not shown here. */
@OptIn(DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)
class LoadedModuleTest {
    private suspend inline fun until(what: () -> Boolean) {
        while (!what()) delay(1)
    }

    private fun EditorDocument.choose(vararg path: String) {
        var entries = commands()
        for (label in path.dropLast(1)) entries = entries.single { it.label == label }.children!!
        entries.single { it.label == path.last() }.action()
    }

    @Test
    fun bringsItsFileTypes() = loadedModule {
        assertEquals("notes", module.id)
        assertEquals("Notes", module.name)
        assertEquals("note", type.id)
        assertEquals(listOf("note"), type.extensions)
        // The same picture: the vector's own equality compares its paths.
        assertEquals(NoteType.icon, type.icon)
    }

    @Test
    fun saysWhatItOffers() = loadedModule {
        assertTrue(module.offers(CardPicturesCodec))
        assertFalse(module.offers(CardProgramCodec))
    }

    /** This test's own directory has no fonts beside it. */
    @Test
    fun looksForTheProgramsFontsBesideTheProgram() = loadedModule {
        type.open(program, file("a.note", "first"))
        until { program.log.entries.size == 2 }
        val beside = assertNotNull(programDirectory()).text
        for ((said, font) in program.log.entries.zip(listOf("fonts/toolkit-symbols.ttf", "ditto-fonts"))) {
            assertTrue(font in said.message, said.message)
            assertTrue("$beside/$font" in said.detail.orEmpty(), said.detail)
        }
    }

    @Test
    fun opensAndSaves() = loadedModule {
        val file = file("a.note", "first")
        val document = assertNotNull(type.open(program, file))
        assertEquals(file.text, document.file?.text)
        assertEquals("a.note", document.title)
        assertEquals(listOf("*.txt"), document.dropPatterns)
        document.choose("Write", "B")
        until { document.dirty }
        assertFalse(document.commands()[0].children!![1].enabled)
        assertEquals("first", text(file))
        document.saveToItsFile(files)
        assertFalse(document.dirty)
        assertEquals("B", text(file))
        document.undo!!.undo()
        until { document.dirty }
    }

    @Test
    fun aChangeWhileItIsWrittenStaysUnsaved() = loadedModule {
        val file = file("a.note", "first")
        val document = assertNotNull(type.open(program, file))
        document.choose("Write", "A")
        until { document.dirty }
        val taken = document.snapshot()!!
        document.choose("Write", "B")
        taken.write(files, file)
        assertEquals("A", text(file))
        until { document.undo!!.history.size == 2 }
        taken.savedAs(file)
        assertTrue(document.dirty)
        until { document.undo!!.savedAt == 1 }
        assertTrue(document.dirty)
        document.undo!!.undo()
        until { !document.dirty }
    }

    @Test
    fun keepsUnsavedWorkWhileTheProgramsThreadWaits() {
        val thread = newSingleThreadContext("module")
        loadedModule(thread) {
            val document = assertNotNull(type.new(program))
            until { document.commands().isNotEmpty() }
            document.choose("Write", "A")
            until { document.dirty }
            val copy = directory.resolve("copy.note")
            // As the host does when the system ends the program.
            runBlocking(Dispatchers.Default) { withTimeout(5.seconds) { document.crashCopy()!!.write(files, copy) } }
            assertEquals("A", text(copy))
        }
        thread.close()
    }

    @Test
    fun aNewDocumentIsThereAtOnce() = loadedModule {
        val document = assertNotNull(type.new(program))
        assertTrue(document.untitled)
        assertEquals("Untitled", document.title)
        // Asked before the module made it.
        document.dropped(listOf(FilePath.of("/x/one.txt"), FilePath.of("/x/two.txt")))
        until { document.dirty }
        assertEquals("New note", document.title)
        assertEquals("Write one.txt, two.txt", document.undo!!.history.single().name)
        val file = directory.resolve("new.note")
        document.snapshot()!!.run {
            write(files, file)
            savedAs(file)
        }
        assertEquals("one.txt, two.txt", text(file))
        until { document.title == "new.note" }
        assertFalse(document.untitled)
        assertFalse(document.dirty)
    }

    @Test
    fun goesThroughItsHistory() = loadedModule {
        val document = assertNotNull(type.new(program))
        until { document.commands().isNotEmpty() }
        repeat(3) { document.choose("Write", "A") }
        until { document.undo!!.history.size == 3 }
        document.undo!!.jumpTo(1)
        until { document.undo!!.future.size == 2 }
        document.undo!!.redo()
        until { document.undo!!.history.size == 2 }
        assertTrue(document.undo!!.canRedo)
    }

    @Test
    fun saysWhyAFileDoesNotRead() = loadedModule {
        val refused = assertFailsWith<IllegalArgumentException> { type.open(program, file("b.note", "broken")) }
        assertEquals("b.note is broken", refused.message)
        assertNull(type.open(program, file("c.note", "other")))
    }

    @Test
    fun noticesAndTheirActions() = loadedModule {
        val document = assertNotNull(type.new(program))
        until { document.commands().isNotEmpty() }
        document.choose("Tell")
        until { program.notices.isNotEmpty() }
        assertEquals("Written", program.notices.single().text)
        program.notices.single().actions.single().onClick()
        until { document.undo!!.history.singleOrNull()?.name == "Write again" }
    }

    @Test
    fun savesThroughTheProgramsQuestions() = loadedModule {
        val document = assertNotNull(type.new(program))
        until { document.commands().isNotEmpty() }
        val file = directory.resolve("out.txt")
        program.saveTo = file
        document.choose("Export")
        until { files.kind(file) != null }
        assertEquals("exported", text(file))
    }

    @Test
    fun printsCards() = loadedModule {
        val first = module.cards.single().cards(files, file("a.note", "ab"))
        val layer = first.single().layers.single()
        assertEquals(2, layer.widthPx)
        // More are read than are kept.
        repeat(20) { module.cards.single().cards(files, file("n$it.note", "$it")) }
        assertContentEquals("aaaabbbb".encodeToByteArray(), layer.pixels())
    }
}
