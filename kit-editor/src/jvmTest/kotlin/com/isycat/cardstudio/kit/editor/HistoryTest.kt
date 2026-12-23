package com.isycat.cardstudio.kit.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HistoryTest {
    private var clock = 0L
    private val history = History<Int>(limit = 3, coalesceMillis = 1000, now = { clock })

    @Test
    fun `undo goes back and redo comes forward again`() {
        history.record(1)
        history.record(2)
        assertEquals(2, history.undo(3))
        assertEquals(1, history.undo(2))
        assertNull(history.undo(1))
        assertEquals(2, history.redo(1))
        assertEquals(3, history.redo(2))
        assertFalse(history.canRedo)
    }

    @Test
    fun `a new edit clears what could be redone`() {
        history.record(1)
        history.undo(2)
        assertTrue(history.canRedo)
        history.record(1)
        assertFalse(history.canRedo)
    }

    @Test
    fun `edits with one key close together are undone as one`() {
        history.record(1, key = "name")
        clock += 500
        history.record(2, key = "name")
        clock += 2000
        history.record(3, key = "name")
        assertEquals(3, history.undo(4))
        assertEquals(1, history.undo(3))
        assertFalse(history.canUndo)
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
        assertEquals(1, history.undo(4))
        assertFalse(history.canUndo)
    }

    @Test
    fun `only the last edits up to the limit are kept`() {
        (1..5).forEach { history.record(it) }
        assertEquals(5, history.undo(6))
        assertEquals(4, history.undo(5))
        assertEquals(3, history.undo(4))
        assertNull(history.undo(3))
    }

    @Test
    fun `rewrite changes every remembered state`() {
        history.record(1)
        history.record(2)
        history.undo(3)
        history.rewrite { it * 10 }
        assertEquals(10, history.undo(20))
        assertEquals(20, history.redo(10))
        assertEquals(30, history.redo(20))
    }

    @Test
    fun `steps keep their names through undo and redo, and a step is named as a whole`() {
        history.record(1, name = "Change name")
        history.beginStep("Add pictures")
        history.record(2, name = "Add picture")
        history.record(3, name = "Add picture")
        history.endStep()
        assertEquals("Add pictures", history.undoName)
        history.undo(4)
        assertEquals("Add pictures", history.redoName)
        assertEquals("Change name", history.undoName)
        history.redo(2)
        assertEquals("Add pictures", history.undoName)
    }

    @Test
    fun `an edit that gives no name is "Edit card"`() {
        history.record(1)
        assertEquals(History.UNNAMED, history.undoName)
    }
}
