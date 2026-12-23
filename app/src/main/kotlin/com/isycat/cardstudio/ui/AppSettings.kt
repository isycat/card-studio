package com.isycat.cardstudio.ui

import com.isycat.cardstudio.plugin.Exporter
import com.isycat.cardstudio.plugins.PluginEntry
import com.isycat.cardstudio.plugins.PluginManager
import com.isycat.compose.ui.FileTypesOffer
import java.awt.Desktop

/**
 * What the app's Preferences page changes: the plugins (loaded when the app starts, so a change shows after a restart),
 * the order of the exports, and the offer to open cardSTUDIO's files on a double-click. [say] tells the person the result.
 */
class AppSettings(
    val plugins: PluginManager,
    val priorities: ExportPriorities,
    /** Every way to export now: the app's own, then the plugins'. */
    val exporters: () -> List<Exporter>,
    val fileTypes: FileTypesOffer,
    private val pickPlugin: suspend () -> java.io.File?,
    private val say: (String) -> Unit,
) {
    /** Asks for a .csplugin (or an older .chplugin), copies it into the plugins folder and loads it. */
    suspend fun loadPlugin() {
        pickPlugin()?.let(::installPlugin)
    }

    /** Copies the plugin [file] into the plugins folder and loads it. */
    fun installPlugin(file: java.io.File) {
        plugins.install(file).fold(
            { say("Loaded ${it.plugin.name}. Its tabs show after cardSTUDIO restarts") },
            { say("Couldn't load ${file.name}: ${it.message}") },
        )
    }

    /** Unloads [plugin] if it's loaded and deletes it from the plugins folder. */
    fun removePlugin(plugin: PluginEntry) {
        say(plugins.remove(plugin.file).fold({ "Removed ${plugin.label}" }, { it.message ?: "Couldn't remove ${plugin.label}" }))
    }

    /** Switches [plugin] on or off; its tabs follow when cardSTUDIO restarts. */
    fun enablePlugin(plugin: PluginEntry, enabled: Boolean) {
        plugins.setEnabled(plugin.file, enabled).fold(
            { say("${if (enabled) "Switched on" else "Switched off"} ${plugin.label}. Its tabs follow after cardSTUDIO restarts") },
            { say("Couldn't load ${plugin.file.name}: ${it.message}") },
        )
    }

    /** Shows the plugins folder in the file manager, making it first if need be. */
    fun openPluginsFolder() {
        runCatching {
            plugins.dir.mkdirs()
            Desktop.getDesktop().open(plugins.dir)
        }.onFailure { say("Couldn't open ${plugins.dir.path}: ${it.message}") }
    }

    /** Where [exporter] comes from: a plugin's name and version, or null for the app's own. */
    fun sourceOf(exporter: Exporter): String? = plugins.exporters.firstOrNull { it.exporter === exporter }?.plugin?.label

    /** The exporters that share the export button, highest priority first. */
    val buttonExporters: List<Exporter> get() = buttonExporters(exporters(), priorities::priorityOf)
}
