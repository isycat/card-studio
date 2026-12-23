package com.isycat.cardstudio.kit.dev

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.ui.Tooltip
import com.isycat.cardstudio.plugin.MicroApp
import com.isycat.cardstudio.plugin.MicroAppHost
import com.isycat.cardstudio.plugin.PluginCard
import com.isycat.cardstudio.shell.ShellTheme
import com.isycat.compose.ui.AppLayout
import com.isycat.compose.ui.AppTabButton
import com.isycat.compose.ui.AppTabItem
import com.isycat.compose.ui.TabPlacement
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO

/*
 * A stand-in for cardSTUDIO, for working on the plugin without the app: its theme, its rail with the project menu
 * (which shows the selected tab's own items, as the app does), its status bar, and the way it routes keys.
 */

/** The app's own theme ([ShellTheme]): its colours, shapes and the bundled Roboto, so a plugin looks here as it does there. */
@Composable
fun DevTheme(content: @Composable () -> Unit) = ShellTheme(content)

/** What the app offers a microapp, kept in memory: cards sent to the sheet are counted, `.cscard` files are written. */
class DevHost(override val configDir: File) : MicroAppHost {
    var status by mutableStateOf("Ready")
    val cards = mutableStateListOf<PluginCard>()

    override val projectName = "Untitled"
    override val cardCount: Int get() = cards.size

    override fun showStatus(message: String) {
        status = message
    }

    override fun addCard(card: PluginCard) {
        cards += card
    }

    /** A zip of the layers' PNGs, standing in for the app's own format. */
    override fun writeCardFile(file: File, card: PluginCard) {
        ZipOutputStream(file.outputStream()).use { zip ->
            card.layers.forEachIndexed { i, layer ->
                zip.putNextEntry(ZipEntry("$i-${layer.tag}.png"))
                ImageIO.write(layer.image, "png", zip)
                zip.closeEntry()
            }
        }
    }
}

/**
 * The app's window around [app]: the rail (the project menu, the sheet, [app]'s tab and the settings), the selected
 * tab, and the status bar. Keys go to [app] first, then to undo and redo, as in the app.
 */
@Composable
fun DevShell(app: MicroApp, host: DevHost) {
    var selected by remember { mutableStateOf(1) }
    var menuOpen by remember { mutableStateOf(false) }
    val tabs =
        listOf(
            AppTabItem("Sheet") { Icon(Icons.Default.GridView, null) },
            AppTabItem(app.title) { app.Icon() },
            AppTabItem(icon = { Icon(Icons.Default.Settings, "Settings") }, tooltip = { Tooltip("Settings") }, atEnd = true),
        )
    val buttons =
        listOf(
            AppTabButton(
                icon = { Icon(Icons.Default.Menu, "Project menu") },
                anchored = { DevMenu(menuOpen, app) { menuOpen = false } },
                onClick = { menuOpen = true },
            ),
        )
    Box(Modifier.fillMaxSize().onKeyEvent { event -> selected == 1 && shellKey(app, event) }) {
        AppLayout(
            tabs = tabs,
            selectedTabIndex = selected,
            onTabSelected = { selected = it },
            bottomBar = { DevStatusBar(host) },
            accentColor = MaterialTheme.colorScheme.primary,
            tabContainerColor = MaterialTheme.colorScheme.background,
            tabPlacement = TabPlacement.Side,
            buttons = buttons,
        ) {
            if (selected == 1) {
                app.Content(host)
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Not part of the stand-in", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** The app's routing of a key no field took: the tab's own shortcuts first, then undo and redo. */
fun shellKey(app: MicroApp, event: KeyEvent): Boolean {
    if (app.onKeyEvent(event)) return true
    if (event.type != KeyEventType.KeyDown || !(event.isCtrlPressed || event.isMetaPressed)) return false
    val history = app.history ?: return false
    return when {
        event.key == Key.Z && !event.isShiftPressed -> history.undo().let { true }
        event.key == Key.Y || (event.key == Key.Z && event.isShiftPressed) -> history.redo().let { true }
        else -> false
    }
}

/** The rail's menu while the tab is selected: its own file items, then undo and redo. */
@Composable
private fun DevMenu(expanded: Boolean, app: MicroApp, close: () -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = close) {
        app.menuItems.forEach { item ->
            MenuRow(item.label, item.icon, item.shortcut, item.enabled) {
                close()
                item.onClick()
            }
        }
        val history = app.history
        if (history != null) {
            HorizontalDivider()
            MenuRow("Undo", Icons.AutoMirrored.Filled.Undo, "Ctrl+Z", history.canUndo) {
                close()
                history.undo()
            }
            MenuRow("Redo", Icons.AutoMirrored.Filled.Redo, "Ctrl+Y", history.canRedo) {
                close()
                history.redo()
            }
        }
    }
}

@Composable
private fun MenuRow(label: String, icon: ImageVector?, shortcut: String?, enabled: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = icon?.let { { Icon(it, null, Modifier.size(20.dp)) } },
        trailingIcon =
        shortcut?.let { keys ->
            {
                Text(
                    keys,
                    Modifier.padding(start = 24.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        enabled = enabled,
        onClick = onClick,
        modifier = Modifier.height(34.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
    )
}

@Composable
private fun DevStatusBar(host: DevHost) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().height(30.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(host.status, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.width(16.dp))
                val count = host.cardCount
                Text(
                    if (count == 1) "1 card" else "$count cards",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
