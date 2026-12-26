package com.isycat.cardstudio.kit.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.isycat.cardstudio.kit.platform.currentTimeMillis
import toolkit.ui.model.DocumentHistory
import toolkit.ui.model.HistoryStep

/**
 * Undo and redo over whole states of type [T], where [state] is the state now and [saved] the one last saved. Each edit
 * [record]s the state it replaces and the step's name, as Undo and Redo show it ("Change name"). Edits made inside a step
 * ([beginStep] to [endStep], like one drag of a picture), or one after another with the same coalescing key within
 * [coalesceMillis] (typing in one field), share one entry, so they're undone together. A step is named by [beginStep], or
 * else by its first edit.
 */
class History<T>(
    state: T,
    saved: T?,
    private val limit: Int = LIMIT,
    private val coalesceMillis: Long = COALESCE_MILLIS,
    private val now: () -> Long = ::currentTimeMillis,
) : DocumentHistory {
    /** A step, and the state to go to when it's undone (or, among the steps undone, redone). */
    private class Entry<T>(val state: T, override val name: String) : HistoryStep

    /** The state now. */
    var state by mutableStateOf(state)
        private set

    /** The state last saved, or null while none has been. */
    var saved by mutableStateOf(saved)
        private set

    private var undos by mutableStateOf(listOf<Entry<T>>())

    // The next to redo last.
    private var redos by mutableStateOf(listOf<Entry<T>>())

    override val history: List<HistoryStep> get() = undos
    override val future: List<HistoryStep> get() = redos.asReversed()
    override val canUndo: Boolean get() = undos.isNotEmpty()
    override val canRedo: Boolean get() = redos.isNotEmpty()
    override val undoLabel: String get() = nextUndo?.let { "Undo ${it.name.lowercaseFirst()}" } ?: "Undo"
    override val redoLabel: String get() = nextRedo?.let { "Redo ${it.name.lowercaseFirst()}" } ?: "Redo"

    override val savedAt: Int
        get() = if (state == saved) undos.size else (undos.map { it.state } + state + redos.asReversed().map { it.state }).indexOf(saved)

    private var lastKey: Any? = null
    private var lastAt = 0L
    private var depth = 0
    private var stepRecorded = false
    private var stepName: String? = null

    /** Makes [after] the state, as an edit named [name]. A new edit clears what could be redone. */
    fun record(after: T, key: Any? = null, name: String = UNNAMED) {
        val at = now()
        val merged = if (depth > 0) stepRecorded else key != null && key == lastKey && at - lastAt < coalesceMillis
        if (!merged) undos = (undos + Entry(state, stepName.takeIf { depth > 0 } ?: name)).takeLast(limit)
        state = after
        redos = emptyList()
        if (depth > 0) stepRecorded = true
        lastKey = key
        lastAt = at
    }

    override fun undo(): HistoryStep? {
        val step = undos.lastOrNull() ?: return null
        undos = undos.dropLast(1)
        redos = redos + Entry(state, step.name)
        state = step.state
        lastKey = null
        return step
    }

    override fun redo(): HistoryStep? {
        val step = redos.lastOrNull() ?: return null
        redos = redos.dropLast(1)
        undos = undos + Entry(state, step.name)
        state = step.state
        lastKey = null
        return step
    }

    override fun jumpTo(depth: Int) {
        while (undos.size > depth && undo() != null) Unit
        while (undos.size < depth && redo() != null) Unit
    }

    /**
     * Starts a step: the edits until [endStep] are undone as one, named [name] (or by the first edit when null). Steps
     * nest; only the outermost counts.
     */
    fun beginStep(name: String? = null) {
        if (depth++ == 0) {
            stepRecorded = false
            stepName = name
        }
    }

    fun endStep() {
        if (depth > 0) depth--
        if (depth == 0) stepName = null
        lastKey = null
    }

    /**
     * Notes that [written] was saved. Every state kept is rewritten with [transform], which carries into them what isn't
     * an edit, a saved picture's new path.
     */
    fun saved(written: T, transform: (T) -> T) {
        undos = undos.map { Entry(transform(it.state), it.name) }
        redos = redos.map { Entry(transform(it.state), it.name) }
        state = transform(state)
        saved = written
        lastKey = null
    }

    private fun String.lowercaseFirst() = replaceFirstChar(Char::lowercase)

    companion object {
        const val LIMIT = 200
        const val COALESCE_MILLIS = 1500L

        /** The name of an edit that gives none. */
        const val UNNAMED = "Edit card"
    }
}
