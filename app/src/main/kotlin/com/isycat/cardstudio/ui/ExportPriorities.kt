package com.isycat.cardstudio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.isycat.cardstudio.plugin.Exporter

/**
 * How the exporters are ranked for the export button, as the person set it ([values], by exporter id); [onChange] hears
 * every change, to keep it. The one with the highest priority takes the button, and the rest of those within 1 of it
 * share it.
 */
class ExportPriorities(initial: Map<String, Double> = emptyMap(), private val onChange: (Map<String, Double>) -> Unit = {}) {
    /** The priorities the person changed, by exporter id. */
    var values by mutableStateOf(initial)
        private set

    /** [exporter]'s priority for the export button: the person's, when they changed it, or its own. */
    fun priorityOf(exporter: Exporter): Double = values[exporter.id] ?: exporter.buttonPriority

    /** Sets [exporter]'s priority; with null, or its own, it goes back to its own and the change is forgotten. */
    fun set(exporter: Exporter, priority: Double?) {
        val changed =
            if (priority == null || priority == exporter.buttonPriority) values - exporter.id else values + (exporter.id to priority)
        if (changed == values) return
        values = changed
        onChange(changed)
    }
}
