package com.isycat.cardstudio.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SaveAs
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.AppState
import com.isycat.compose.components.ClassicButtonDefaults
import com.isycat.compose.components.HoverTooltip
import com.isycat.compose.components.StatusBubbleHost
import com.isycat.compose.components.clearFocusOnPress
import java.awt.datatransfer.Transferable

/**
 * The export button: the exporters with the highest priority share it side by side (the app's own "Export N layers"
 * writes every tag's PNG), and the arrow beside it opens the rest, then a single tag's PNG. All are disabled from a
 * press until that export is done, and the one running says it's exporting.
 */
@Composable
internal fun ExportButton(state: AppState, actions: Actions, modifier: Modifier = Modifier) {
    val tags = state.usedTags
    val ready = !actions.exporting && state.layout?.fits == true && tags.isNotEmpty()
    var open by remember { mutableStateOf(false) }
    val onButton = actions.buttonExporters
    val segment = RoundedCornerShape(4.dp)
    Row(modifier.height(ExportHeight), verticalAlignment = Alignment.CenterVertically) {
        onButton.forEachIndexed { index, exporter ->
            val first = index == 0
            val tip =
                when {
                    exporter.id == PngExport.ID -> "One full-resolution PNG per tag, across every card"
                    else -> listOfNotNull(exporter.label, actions.sourceOf(exporter)?.let { "from $it" }).joinToString(", ")
                } + actions.keyLabel(SheetKeys.export)?.takeIf { first }?.let { " ($it)" }.orEmpty()
            HoverTooltip(tooltip = { Tooltip(tip) }, Modifier.weight(1f).padding(start = if (first) 0.dp else 2.dp)) {
                Button(
                    onClick = { actions.export(exporter) },
                    enabled = ready,
                    colors = ClassicButtonDefaults.buttonColors(),
                    // Only the first segment is rounded on its outer side; the arrow rounds off the other end.
                    shape = if (first) RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50) else segment,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.fillMaxSize().testTag("export-button"),
                ) {
                    if (actions.runningExport == exporter.id) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
                        Text("Exporting…", Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { exporter.Icon() }
                        Text(exporter.label, Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Box {
            val menu = actions.menuExporters
            Button(
                onClick = { open = true },
                enabled = ready,
                colors = ClassicButtonDefaults.buttonColors(),
                shape = RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50),
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.padding(start = 2.dp).fillMaxHeight(),
            ) { Icon(Icons.Default.ArrowDropDown, "More ways to export") }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                val close = { open = false }
                menu.forEach { exporter ->
                    MenuItem(exporter.label, close, leadingIcon = {
                        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { exporter.Icon() }
                    }) {
                        actions.export(exporter)
                    }
                }
                if (menu.isNotEmpty()) HorizontalDivider()
                MenuHeading("One layer as PNG")
                tags.forEach { tag ->
                    MenuItem("Export ${tag.name} only", close, leadingIcon = { TagDot(tag) }) { actions.export(tag) }
                }
            }
        }
    }
}

private val ExportHeight = 40.dp

@Composable
internal fun Tooltip(text: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small, shadowElevation = 4.dp) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
    }
}

/** Accepts files or image data dragged in from outside the app, highlighting while hovered. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun Modifier.fileDropTarget(onDrop: (Transferable) -> Unit): Modifier {
    var hovering by remember { mutableStateOf(false) }
    val target =
        remember(onDrop) {
            object : DragAndDropTarget {
                override fun onEntered(event: DragAndDropEvent) {
                    hovering = true
                }

                override fun onExited(event: DragAndDropEvent) {
                    hovering = false
                }

                override fun onEnded(event: DragAndDropEvent) {
                    hovering = false
                }

                override fun onDrop(event: DragAndDropEvent): Boolean {
                    hovering = false
                    onDrop(event.awtTransferable)
                    return true
                }
            }
        }
    val highlight = if (hovering) Modifier.border(2.dp, MaterialTheme.colorScheme.primary) else Modifier
    return this.dragAndDropTarget(shouldStartDragAndDrop = { true }, target = target).then(highlight)
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun Placeholder(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
