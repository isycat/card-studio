package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.compose.components.ClassicButtonDefaults

// The panels' choices: segmented pills, dropdown pickers and switches.

/** A choice between a few options, as one pill split into segments; the chosen one is filled. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .height(ControlHeight)
            .clip(ControlShape)
            .border(1.dp, colors.outline, ControlShape)
            .selectableGroup(),
    ) {
        options.forEachIndexed { index, (option, label) ->
            if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(colors.outline))
            val chosen = option == selected
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (chosen) colors.secondaryContainer else Color.Transparent)
                    .selectable(selected = chosen, role = Role.RadioButton, onClick = { onSelect(option) })
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (chosen) colors.onSecondaryContainer else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** One choice in a [Picker]: its [label], an optional [detail] line under it in the menu, and an optional [icon]. */
class PickOption<T>(val value: T, val label: String, val detail: String? = null, val icon: (@Composable () -> Unit)? = null)

/**
 * compose-lib's dropdown as cardSTUDIO's panels style it (the same height, corners and text), with an icon beside each
 * choice where it has one (type symbols) and a smaller line under it in the menu ([PickOption.detail]).
 */
@Composable
fun <T> Picker(
    options: List<PickOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Choose",
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    var width by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    val current = options.firstOrNull { it.value == selected }
    val colors = MaterialTheme.colorScheme
    val anyIcons = options.any { it.icon != null }
    Box(modifier.height(ControlHeight).onSizeChanged { width = with(density) { it.width.toDp() } }) {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            colors = ClassicButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
            border = ClassicButtonDefaults.outlinedButtonBorder(enabled),
            contentPadding = PaddingValues(start = 12.dp, end = 6.dp),
            shape = ControlShape,
            modifier = Modifier.fillMaxWidth(),
        ) {
            current?.icon?.let {
                Box(Modifier.size(ControlIconSize), contentAlignment = Alignment.Center) { it() }
                Spacer(Modifier.width(8.dp))
            }
            Text(
                current?.label ?: placeholder,
                Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                color = if (current == null) colors.onSurfaceVariant else colors.onSurface,
            )
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        // As wide as its longest choice, and at least as wide as the picker, so the menu lines up under it.
        PopupMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.pickerMenu(width)) {
            PickerMenuItems(options, selected) {
                expanded = false
                onSelect(it)
            }
        }
    }
}

/**
 * A picker's choices as menu entries, each with its icon where any has one, its smaller [PickOption.detail] line, and a
 * tick on the chosen one: what a [Picker]'s menu holds, and what a field's menu on the card holds too. Each entry is as
 * wide as the menu ([pickerMenu] sizes it to the widest), and a label wider than the widest menu ends with an ellipsis.
 *
 * The entries are rows of the kit's own rather than Material's menu items, which are never wider than 280 dp: a long
 * label ("Special Illustration Rare") was cut at that, or by a width measured apart from the entry.
 */
@Composable
fun <T> ColumnScope.PickerMenuItems(options: List<PickOption<T>>, selected: T, onSelect: (T) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val anyIcons = options.any { it.icon != null }
    options.forEach { option ->
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = PickerEntryHeight)
                .clickable { onSelect(option.value) }
                .padding(horizontal = PickerEntryPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (anyIcons) {
                Box(Modifier.size(PickerIconSize), contentAlignment = Alignment.Center) { option.icon?.invoke() }
                Spacer(Modifier.width(PickerEntryPadding))
            }
            Column(Modifier.weight(1f)) {
                Text(option.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                option.detail?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(PickerEntryPadding))
            Box(Modifier.size(PickerTickSize)) {
                if (option.value == selected) Icon(Icons.Default.Check, null, tint = colors.primary)
            }
        }
    }
}

/**
 * A picker's menu: as wide as its widest entry ([PickerMenuItems] laid out, not measured apart), at least [min] and at
 * most [MenuMaxWidth].
 */
fun Modifier.pickerMenu(min: Dp): Modifier = widthIn(min = min, max = maxOf(min, MenuMaxWidth))

/** The widest a picker's menu grows to fit its choices: the side panel's width. */
val MenuMaxWidth = RightPanelWidth

// A menu entry as Material's menu items have it: its least height, the padding at its ends and between its parts, and
// the size of its icon and its tick.
private val PickerEntryHeight = 48.dp
private val PickerEntryPadding = 12.dp
private val PickerIconSize = 20.dp
private val PickerTickSize = 18.dp

/** An on/off setting: its label, and a switch at the right. */
@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, hint: String? = null) {
    Row(modifier.fillMaxWidth().heightIn(min = ControlHeight), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            hint?.let { Hint(it) }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** [SwitchRow] with [onChange] last, for a trailing lambda: the label left, the switch at the right. */
@Composable
fun SwitchSetting(label: String, checked: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) {
    SwitchRow(label, checked, onChange, hint = hint)
}
