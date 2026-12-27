package com.isycat.cardstudio.kit.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HistoryTest {
    private var clock = 0L
    private val history = History(0, saved = 0, limit = 3, coalesceMillis = 1000, now = { clock })

    @Test
    fun `undo goes back and redo comes forward again`() {
        history.record(1)
        history.record(2)
        history.undo()
        assertEquals(1, history.state)
        history.undo()
        assertEquals(0, history.state)
        assertNull(history.undo())
        history.redo()
        history.redo()
        assertEquals(2, history.state)
        assertFalse(history.canRedo)
    }

    @Test
    fun `a new edit clears what could be redone`() {
        history.record(1)
        history.undo()
        assertTrue(history.canRedo)
        history.record(2)
        assertFalse(history.canRedo)
    }

    @Test
    fun `edits with one key close together are undone as one`() {
        history.record(1, key = "name")
        clock += 500
        history.record(2, key = "name")
        clock += 2000
        history.record(3, key = "name")
        history.undo()
        assertEquals(2, history.state)
        history.undo()
        assertEquals(0, history.state)
    }

    @Test
    fun `a step is undone as one, however deep`() {
        history.beginStep()
        history.record(1)
        history.beginStep()
        history.record(2)
        history.endStep()
        history.record(3)
        history.endStep()
        history.undo()
        assertEquals(0, history.state)
        assertFalse(history.canUndo)
    }

    @Test
    fun `only the last edits up to the limit are kept`() {
        (1..5).forEach { history.record(it) }
        while (history.undo() != null) Unit
        assertEquals(2, history.state)
        assertEquals(-1, history.savedAt)
    }

    @Test
    fun `saving carries what it changed into every remembered state`() {
        history.record(1)
        history.record(2)
        history.undo()
        history.saved(10) { it * 10 }
        assertEquals(10, history.state)
        assertEquals(1, history.savedAt)
        history.redo()
        assertEquals(20, history.state)
        assertEquals(1, history.savedAt)
    }

    @Test
    fun `steps keep their names through undo and redo, and a step is named as a whole`() {
        history.record(1, name = "Change name")
        history.beginStep("Add pictures")
        history.record(2, name = "Add picture")
        history.record(3, name = "Add picture")
        history.endStep()
        assertEquals("Undo add pictures", history.undoLabel)
        history.undo()
        assertEquals("Redo add pictures", history.redoLabel)
        assertEquals("Undo change name", history.undoLabel)
        history.redo()
        assertEquals("Undo add pictures", history.undoLabel)
    }

    @Test
    fun `the history can be stepped to any depth`() {
        (1..3).forEach { history.record(it) }
        history.jumpTo(1)
        assertEquals(1, history.state)
        history.jumpTo(3)
        assertEquals(3, history.state)
    }
}
