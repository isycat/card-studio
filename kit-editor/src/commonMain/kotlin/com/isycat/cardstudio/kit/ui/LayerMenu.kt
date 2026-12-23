package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The menu over the preview's top-left corner that picks what the preview shows: the whole card and each of its print
 * [layers] (bottom first), each one shown or hidden on its own. A click on an entry toggles it and leaves the menu open.
 */
@Composable
fun LayerMenu(layers: List<String>, shown: ShownLayers, onChange: (ShownLayers) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Hover("Pick which layers the preview shows") {
            OverlaySurface(
                Modifier
                    .clip(MaterialTheme.shapes.small)
                    .clickable { open = true }
                    .pointerHoverIcon(PointerIcon.Hand)
                    .testTag(LAYER_MENU_TAG),
            ) {
                Row(
                    Modifier.padding(start = 8.dp, end = 4.dp).widthIn(max = LayerMenuMaxWidth).padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Outlined.Layers, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                    Text(
                        shown.summary(layers),
                        Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(Icons.Default.ArrowDropDown, "Layers", Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                }
            }
        }
        PopupMenu(expanded = open, onDismissRequest = { open = false }) {
            LayerEntry(CARD_ENTRY, shown.card) { onChange(shown.toggledCard()) }
            layers.forEach { tag -> LayerEntry("$tag layer", tag in shown.layers) { onChange(shown.toggled(tag)) } }
        }
    }
}

/** One entry of [LayerMenu]: a tick box and the [label]. A click toggles it; the menu stays open. */
@Composable
private fun LayerEntry(label: String, checked: Boolean, onToggle: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        onClick = onToggle,
        leadingIcon = { Checkbox(checked = checked, onCheckedChange = null) },
        modifier = Modifier.height(MenuEntryHeight).checkbox(checked).testTag("$LAYER_ENTRY_TAG$label"),
        contentPadding = PaddingValues(horizontal = 12.dp),
    )
}

// Says to accessibility services and tests that an entry is a tick box, and whether it's ticked.
private fun Modifier.checkbox(checked: Boolean): Modifier = semantics {
    role = Role.Checkbox
    toggleableState = ToggleableState(checked)
}

/** Test tag of [LayerMenu]'s button. */
const val LAYER_MENU_TAG = "layer-menu"

/** Test tag prefix of [LayerMenu]'s entries, followed by the entry's label ("Card", "White layer"). */
const val LAYER_ENTRY_TAG = "layer-entry-"

/** The name of the menu's entry for the whole card. */
internal const val CARD_ENTRY = "Card"

/** The widest [LayerMenu]'s button grows; past it, its summary is cut short. */
private val LayerMenuMaxWidth = 140.dp
