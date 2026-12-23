package com.isycat.cardstudio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.plugin.Exporter
import com.isycat.cardstudio.plugin.PluginApi
import com.isycat.cardstudio.plugins.PluginEntry
import com.isycat.compose.components.ClassicButtonDefaults
import com.isycat.compose.components.middleDragScroll
import com.isycat.compose.components.scrollKeys
import kotlinx.coroutines.launch

/** The app's own settings, rather than the project's: its plugins, exports and shortcuts. */
@Composable
fun SettingsScreen(settings: AppSettings) {
    val plugins = settings.plugins
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    Column(
        Modifier.fillMaxSize().scrollKeys(scroll).middleDragScroll(scroll).verticalScroll(scroll).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SectionTitle("Plugins")
            Text(
                "Plugins add kinds of card to cardSTUDIO. Each is a .${PluginApi.EXTENSION} file in the plugins folder beside cardSTUDIO " +
                    "(${plugins.dir.path}). The ones switched on load when it starts, so a change shows after a restart; " +
                    "one switched off stays in the folder until it's switched back on. Loading a plugin from elsewhere copies it there.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { scope.launch { settings.loadPlugin() } }) { Text("Load plugin…") }
                OutlinedButton(
                    onClick = settings::openPluginsFolder,
                    colors = ClassicButtonDefaults.outlinedButtonColors(),
                    border = ClassicButtonDefaults.outlinedButtonBorder(),
                ) {
                    Icon(Icons.Outlined.FolderOpen, null, Modifier.padding(end = 8.dp))
                    Text("Open plugins folder")
                }
            }
            val entries = plugins.entries
            if (entries.isEmpty()) {
                Text("No plugins yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            entries.forEach { plugin ->
                PluginRow(plugin, onEnable = { settings.enablePlugin(plugin, it) }, onRemove = { settings.removePlugin(plugin) })
            }
            SectionTitle("Exports", Modifier.padding(top = 16.dp))
            Text(
                "Ways to export, from cardSTUDIO and its plugins. The one with the highest priority takes the export button, " +
                    "and any less than 1 below it share it, highest first; the rest are in the menu beside it. Leave a " +
                    "priority empty to keep the export's own.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val onButton = settings.buttonExporters.toSet()
            byPriority(settings.exporters(), settings.priorities::priorityOf).forEach { exporter ->
                ExportRow(
                    exporter,
                    source = settings.sourceOf(exporter) ?: "Built in",
                    priority = settings.priorities.values[exporter.id],
                    onButton = exporter in onButton,
                    onPriority = { settings.priorities.set(exporter, it) },
                )
            }
            if (settings.fileTypes.possible) {
                SectionTitle("Files", Modifier.padding(top = 16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Offer to open cardSTUDIO's files on a double-click",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = settings.fileTypes.offering,
                        onCheckedChange = settings.fileTypes::offering,
                        modifier = Modifier.testTag("offer-file-types"),
                    )
                }
            }
        }
    }
}

/**
 * One plugin: its name and version, its file and the tabs it adds, with a switch that turns it on and off and a button
 * that removes it. A switched-off plugin is dimmed; one that's on but wouldn't load says why.
 */
@Composable
private fun PluginRow(plugin: PluginEntry, onEnable: (Boolean) -> Unit, onRemove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tabs = plugin.loaded?.plugin?.microApps?.map { it.title }.orEmpty()
    val detail =
        when {
            !plugin.enabled -> "${plugin.file.name} · off, so its tabs aren't loaded"
            plugin.error != null -> "${plugin.file.name} · couldn't be loaded: ${plugin.error}"
            tabs.isNotEmpty() -> "${plugin.file.name} · adds ${tabs.joinToString()}"
            else -> plugin.file.name
        }
    Surface(Modifier.fillMaxWidth().testTag("plugin"), shape = MaterialTheme.shapes.medium, color = colors.surfaceContainer) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(Icons.Outlined.Extension, null, tint = if (plugin.enabled) colors.primary else colors.outline)
            Column(Modifier.weight(1f)) {
                Text(
                    plugin.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (plugin.enabled) colors.onSurface else colors.onSurfaceVariant,
                )
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (plugin.enabled && plugin.error != null) colors.error else colors.onSurfaceVariant,
                )
            }
            Switch(
                checked = plugin.enabled,
                onCheckedChange = onEnable,
                modifier = Modifier.testTag("plugin-switch").semantics { contentDescription = "Switch ${plugin.label} on or off" },
            )
            TextButton(onClick = onRemove) { Text("Remove") }
        }
    }
}

/**
 * One way to export: its icon, label and where it's from, whether it's on the export button, and its priority, which
 * shows the export's own as a placeholder until the user types one.
 */
@Composable
private fun ExportRow(exporter: Exporter, source: String, priority: Double?, onButton: Boolean, onPriority: (Double?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().testTag("exporter"), shape = MaterialTheme.shapes.medium, color = colors.surfaceContainer) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            CompositionLocalProvider(LocalContentColor provides colors.primary) {
                Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { exporter.Icon() }
            }
            Column(Modifier.weight(1f)) {
                Text(exporter.label, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                Text(
                    if (onButton) "$source · on the export button" else "$source · in the export menu",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Text("Priority", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            PriorityField(priority, exporter.buttonPriority, onPriority)
        }
    }
}

/** A priority typed as a number; empty goes back to [default], which shows as the placeholder. */
@Composable
private fun PriorityField(value: Double?, default: Double, onChange: (Double?) -> Unit) {
    val stored = value?.plain().orEmpty()
    var text by remember { mutableStateOf(stored) }
    LaunchedEffect(value) { if (text.trim().toDoubleOrNull() != value) text = stored }
    val parsed = text.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
    val valid = text.isBlank() || parsed != null
    PanelField(
        value = text,
        onValueChange = {
            text = it
            when {
                it.isBlank() -> onChange(null)
                else -> it.trim().toDoubleOrNull()?.takeIf { p -> p.isFinite() }?.let(onChange)
            }
        },
        modifier = Modifier.width(96.dp).testTag("priority"),
        placeholder = default.plain(),
        isError = !valid,
        onSubmit = { if (!valid) text = stored },
        onCancel = { text = stored },
        onFocusLost = { if (!valid) text = stored },
    )
}
