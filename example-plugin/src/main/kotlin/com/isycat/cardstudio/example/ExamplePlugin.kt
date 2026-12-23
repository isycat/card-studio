package com.isycat.cardstudio.example

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.plugin.ButtonPriority
import com.isycat.cardstudio.plugin.ExportHost
import com.isycat.cardstudio.plugin.Exporter
import com.isycat.cardstudio.plugin.MicroApp
import com.isycat.cardstudio.plugin.MicroAppHost
import com.isycat.cardstudio.plugin.Plugin

/** The example plugin, named in `META-INF/services/com.isycat.cardstudio.plugin.Plugin`. */
class ExamplePlugin : Plugin {
    override val name = "Example"
    override val version = "1.0"
    override val microApps: List<MicroApp> = listOf(ExampleMicroApp())
    override val exporters: List<Exporter> = listOf(CardListExporter())
}

/**
 * An export that writes where each card prints, page by page, as a text file, then opens it. It asks first, in the
 * app's dialog, whether to list each card's layers. Low priority, so it waits in the menu beside the export button.
 */
private class CardListExporter : Exporter {
    override val id = "com.isycat.cardstudio.example.cardlist"
    override val label = "Export card list"

    @Composable
    override fun Icon() = Icon(Icons.AutoMirrored.Outlined.ListAlt, null)

    override val buttonPriority = ButtonPriority.LOW

    override suspend fun export(host: ExportHost) {
        val withLayers =
            host.dialog<Boolean> { close ->
                var layers by remember { mutableStateOf(true) }
                Text("Export card list", style = MaterialTheme.typography.titleLarge)
                Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = layers, onCheckedChange = { layers = it })
                    Text("List each card's layers", style = MaterialTheme.typography.bodyMedium)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { close(null) }) { Text("Cancel") }
                    Button(onClick = { close(layers) }, Modifier.padding(start = 8.dp)) { Text("Export") }
                }
            } ?: return
        val file = host.pickSaveFile("Export card list", "${host.projectName} cards.txt", "Text files", "txt") ?: return
        val text =
            buildString {
                host.pages.forEachIndexed { index, page ->
                    appendLine("Page ${page.number} (${page.widthMm} x ${page.heightMm} mm)")
                    page.cards.forEach { card ->
                        appendLine("  ${card.name} at ${"%.2f".format(card.xMm)}, ${"%.2f".format(card.yMm)} mm")
                        if (withLayers) card.layers.forEach { appendLine("    ${it.tag.name}: ${it.source ?: "pasted"}") }
                    }
                    host.progress((index + 1f) / host.pages.size)
                }
            }
        file.writeText(text)
        host.showStatus("Exported the card list to ${file.name}")
        host.open(file)
    }
}

/** A tab with a few lines about itself and the open project, and a button that says hello in the status bar. */
private class ExampleMicroApp : MicroApp {
    override val id = "com.isycat.cardstudio.example"
    override val title = "Example"

    @Composable
    override fun Icon() = Icon(Icons.Outlined.Extension, null)

    @Composable
    override fun Content(host: MicroAppHost) {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Example plugin", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(
                "This tab comes from example.csplugin, in the plugins folder beside cardSTUDIO.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "${host.projectName} has ${host.cardCount} card${if (host.cardCount == 1) "" else "s"}.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Button(onClick = { host.showStatus("Hello from the example plugin") }) { Text("Say hello") }
        }
    }
}
