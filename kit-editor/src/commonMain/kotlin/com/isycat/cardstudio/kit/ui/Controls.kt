package com.isycat.cardstudio.kit.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.compose.components.HoverTooltip

/*
 * The editor's form controls, built to cardSTUDIO's panel pattern so the plugin looks like the app it sits in: 32dp
 * tall, 6dp corners, a 1dp outline, text in bodyMedium, labels in a fixed column to the left (SettingRow).
 */

val ControlHeight = 32.dp
val ControlShape = RoundedCornerShape(6.dp)

/**
 * The width of the label column (SettingRow), and of the indent that lines notes up with the controls. Each editor sets
 * its own around its panel; 116dp unless it does.
 */
val LocalLabelWidth = staticCompositionLocalOf { 116.dp }

/** The size of a type symbol or other icon inside a control. */
val ControlIconSize = 18.dp

/**
 * A section of a side panel: a lavender title that folds it away, and its controls spaced under it. Looks like
 * compose-lib's CollapsibleSection as cardSTUDIO uses it, but whether it's folded belongs to [state], so picking a part of
 * the card in the preview can open the section that edits it. [actions] sit at the right of the title, before the arrow.
 */
@Composable
fun PanelSection(
    id: String,
    title: String,
    state: SectionStates,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val collapsed = state.isCollapsed(id)
    val interaction = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .hoverable(interaction)
                .background(colors.surface)
                .clickable(interactionSource = interaction, indication = ripple(color = colors.primary)) { state.toggle(id) }
                .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) { SectionTitle(title) }
            actions()
            Icon(
                if (collapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                contentDescription = if (collapsed) "Expand $title" else "Collapse $title",
            )
        }
        LaidOutInTurn {
            AnimatedVisibility(visible = !collapsed) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) { content() }
            }
        }
    }
}

/** Which panel sections are folded, by id; those named in [startCollapsed] start folded. */
class SectionStates(startCollapsed: Set<String> = emptySet()) {
    private val collapsed = mutableStateMapOf<String, Boolean>().apply { startCollapsed.forEach { put(it, true) } }

    fun isCollapsed(id: String): Boolean = collapsed[id] == true

    fun toggle(id: String) {
        collapsed[id] = !isCollapsed(id)
    }

    fun expand(id: String) {
        collapsed[id] = false
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

/**
 * The heading the controls around are already shown under: an editor's on the card ([PreviewFieldEditor]), which names
 * what it edits. A group of the panels shown in it leaves out its own heading when it says the same ([GroupTitle]).
 */
val LocalHeading = staticCompositionLocalOf<String?> { null }

/** A smaller heading inside a section, for a group of its controls; left out where [LocalHeading] already says it. */
@Composable
fun GroupTitle(text: String, modifier: Modifier = Modifier) {
    if (text == LocalHeading.current) return
    Text(
        text,
        modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** A labelled row of the side panel: [label] in the label column, the control filling the rest. */
@Composable
fun SettingRow(
    label: String,
    modifier: Modifier = Modifier,
    labelWidth: Dp = LocalLabelWidth.current,
    content: @Composable RowScope.() -> Unit,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(Modifier.width(labelWidth).height(ControlHeight).padding(end = 8.dp), contentAlignment = Alignment.CenterStart) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        LaidOutAloneOutOfSight { content() }
    }
}

/** A note under a control, lined up with the controls rather than their labels. */
@Composable
fun SettingHint(text: String, error: Boolean = false, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(start = LocalLabelWidth.current),
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Small grey text: counts, explanations. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A hover tooltip's body, as cardSTUDIO draws them. */
@Composable
fun Tooltip(text: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small, shadowElevation = 4.dp) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
    }
}

/** [content] with a hover tooltip saying [text]. */
@Composable
fun Hover(text: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    HoverTooltip(tooltip = { Tooltip(text) }, modifier) { content() }
}

/** A small icon button with a tooltip, as the app's panels use for row actions. */
@Composable
fun SmallIconButton(tooltip: String, icon: ImageVector, enabled: Boolean = true, size: Dp = 28.dp, onClick: () -> Unit) {
    Hover(tooltip) {
        IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(size)) { Icon(icon, tooltip, Modifier.size(18.dp)) }
    }
}

/**
 * One entry of a menu, as dense as cardSTUDIO's own (not Material's 48dp touch rows), with its [icon] and the keys that
 * do the same ([shortcut]) at the end. Choosing it calls [close], then [action].
 */
@Composable
fun MenuEntry(
    label: String,
    close: () -> Unit,
    icon: ImageVector? = null,
    shortcut: String? = null,
    enabled: Boolean = true,
    action: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        onClick = {
            close()
            action()
        },
        leadingIcon = icon?.let { { Icon(it, null, Modifier.size(18.dp)) } },
        trailingIcon = shortcut?.let { keys ->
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
        modifier = Modifier.height(MenuEntryHeight),
        contentPadding = PaddingValues(horizontal = 12.dp),
    )
}

/** The height of a [MenuEntry], for menus that draw rows of their own among them. */
val MenuEntryHeight = 34.dp
