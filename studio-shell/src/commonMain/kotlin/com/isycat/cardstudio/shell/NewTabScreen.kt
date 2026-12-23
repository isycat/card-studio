package com.isycat.cardstudio.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/**
 * The new tab: a large outlined button for each of [tools], with the icon and title it has on its title bar tabs; and
 * [onOpen] to open a saved project, while [openEnabled]; with no [onOpen] there's no such button.
 */
@Composable
fun NewTabScreen(tools: List<NewTabTool>, onOpen: (() -> Unit)?, openEnabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().padding(32.dp).testTag("new-tab"), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("New tab", style = MaterialTheme.typography.headlineSmall, color = colors.onSurface)
            Spacer(Modifier.height(8.dp))
            Text("Start something new", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(28.dp))
            Tools(tools)
            if (onOpen != null) {
                Spacer(Modifier.height(24.dp))
                TextButton(onClick = onOpen, enabled = openEnabled) {
                    Icon(Icons.Default.FolderOpen, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Open project…")
                }
            }
        }
    }
}

/**
 * The [tools] in rows of as many as fit (at most [TOOLS_PER_ROW]), each row centred, so the grid sits in the middle at
 * any width.
 */
@Composable
private fun Tools(tools: List<NewTabTool>) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val fit = ((maxWidth + TOOL_GAP) / (TOOL_SIZE + TOOL_GAP)).toInt().coerceIn(1, TOOLS_PER_ROW)
        Column(verticalArrangement = Arrangement.spacedBy(TOOL_GAP), horizontalAlignment = Alignment.CenterHorizontally) {
            tools.chunked(fit).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(TOOL_GAP)) {
                    row.forEach { tool -> ToolButton(tool) }
                }
            }
        }
    }
}

/**
 * A tool on the new tab: its icon, large, over its title, on a raised fill with an outline. Under the pointer, with focus
 * or pressed, the fill is stronger and the outline and icon take the accent.
 */
@Composable
private fun ToolButton(tool: NewTabTool) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val lit = hovered || focused || pressed
    val shape = MaterialTheme.shapes.medium
    val background =
        when {
            pressed -> colors.surfaceBright
            lit -> colors.surfaceContainerHighest
            else -> colors.surfaceContainer
        }
    Column(
        Modifier
            .size(TOOL_SIZE)
            .clip(shape)
            .background(background)
            .border(if (lit) 2.dp else 1.dp, if (lit) colors.primary else colors.outlineVariant, shape)
            .hoverable(interaction)
            .focusable(interactionSource = interaction)
            .clickable(interaction, indication = null, role = Role.Button, onClick = tool.onPick)
            .pointerHoverIcon(PointerIcon.Hand)
            .testTag("new-tab-${tool.id}")
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // The tool's own 24dp icon, laid out at a higher density so it's drawn larger, as sharp as ever.
        val density = LocalDensity.current
        Box(Modifier.size(ICON_SIZE), contentAlignment = Alignment.Center) {
            CompositionLocalProvider(
                LocalContentColor provides if (lit) colors.primary else colors.onSurfaceVariant,
                LocalDensity provides Density(density.density * ICON_SCALE, density.fontScale),
            ) { tool.icon() }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            tool.title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val TOOL_SIZE = 168.dp
private val TOOL_GAP = 16.dp
private const val TOOLS_PER_ROW = 4
private val ICON_SIZE = 48.dp
private const val ICON_SCALE = 2f
