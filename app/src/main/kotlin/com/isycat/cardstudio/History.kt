package com.isycat.cardstudio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Undo and redo over whole states of type [T]. Each edit [record]s the state it replaces and the name of the step, as
 * Undo and Redo show it ("Add cards"). Edits made inside a step ([beginStep] to [endStep], like one drag through the card
 * list), or one after another with the same coalescing key within [coalesceMillis] (typing in one field), share one
 * entry, so they're undone together. A step is named by [beginStep], or else by its first edit.
 */
class History<T>(
    private val limit: Int = LIMIT,
    private val coalesceMillis: Long = COALESCE_MILLIS,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Called with the step's name after every edit that made a new undo entry (not one merged into the last). */
    var onRecorded: (name: String) -> Unit = {}

    /** Called after [clear]: the entries are gone. */
    var onCleared: () -> Unit = {}

    private class Entry<T>(val state: T, val name: String)

    private var undos by mutableStateOf(listOf<Entry<T>>())
    private var redos by mutableStateOf(listOf<Entry<T>>())

    val canUndo: Boolean get() = undos.isNotEmpty()
    val canRedo: Boolean get() = redos.isNotEmpty()

    /** The name of the step undo would take back; null with nothing to undo. */
    val undoName: String? get() = undos.lastOrNull()?.name

    /** The name of the step redo would put back; null with nothing to redo. */
    val redoName: String? get() = redos.lastOrNull()?.name

    private var lastKey: Any? = null
    private var lastAt = 0L
    private var depth = 0
    private var stepRecorded = false
    private var stepName: String? = null

    /** Notes that an edit named [name] is replacing [before]. A new edit always clears what could be redone. */
    fun record(before: T, name: String, key: Any? = null) {
        val at = now()
        val merged = if (depth > 0) stepRecorded else key != null && key == lastKey && at - lastAt < coalesceMillis
        val entryName = stepName.takeIf { depth > 0 } ?: name
        if (!merged) undos = (undos + Entry(before, entryName)).takeLast(limit)
        redos = emptyList()
        if (depth > 0) stepRecorded = true
        lastKey = key
        lastAt = at
        if (!merged) onRecorded(entryName)
    }

    /** The state to go back to from [current], which redo then brings back; null with nothing to undo. */
    fun undo(current: T): T? {
        val previous = undos.lastOrNull() ?: return null
        undos = undos.dropLast(1)
        redos = redos + Entry(current, previous.name)
        lastKey = null
        return previous.state
    }

    /** The state undo last left, to go forward to from [current]; null with nothing to redo. */
    fun redo(current: T): T? {
        val next = redos.lastOrNull() ?: return null
        redos = redos.dropLast(1)
        undos = (undos + Entry(current, next.name)).takeLast(limit)
        lastKey = null
        return next.state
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

    /** Forgets everything, as when another project is opened. */
    fun clear() {
        undos = emptyList()
        redos = emptyList()
        lastKey = null
        onCleared()
    }

    /** Rewrites every remembered state with [transform], to carry something that isn't an edit (a reload) into them. */
    fun rewrite(transform: (T) -> T) {
        undos = undos.map { Entry(transform(it.state), it.name) }
        redos = redos.map { Entry(transform(it.state), it.name) }
    }

    companion object {
        const val LIMIT = 200
        const val COALESCE_MILLIS = 1500L
    }
}
