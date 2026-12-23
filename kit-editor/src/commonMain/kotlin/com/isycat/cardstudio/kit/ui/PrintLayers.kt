package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The Print layers group: under [hint], one row per part of the card, with a toggle for each of [layerTags]. A row
 * that differs from its default is marked with [ChangedDot]; focusing a row picks its part in the preview.
 */
@Composable
fun PrintLayersGroup(
    rows: List<PrintLayerRow>,
    layerTags: List<String>,
    hint: String,
    onToggle: (row: PrintLayerRow, tag: String) -> Unit,
) {
    GroupTitle("Print layers")
    Hint(hint)
    rows.forEach { row ->
        Row(Modifier.fillMaxWidth().height(LAYER_ROW).selectsPart(row.part), verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.label,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (row.changed) {
                ChangedDot()
                Spacer(Modifier.width(8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                layerTags.forEach { tag -> TagToggle(tag, tag in row.tags) { onToggle(row, tag) } }
            }
        }
    }
}

/** [tags] with [tag] switched on or off, in the order of [layerTags]. */
fun toggled(tags: List<String>, tag: String, layerTags: List<String>): List<String> = layerTags.filter { (it == tag) != (it in tags) }

/** A print layer tag that's on (filled, ticked) or off (outlined), clicked to switch. */
@Composable
fun TagToggle(tag: String, on: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .width(TAG_WIDTH)
            .height(TAG_HEIGHT)
            .clip(shape)
            .background(if (on) colors.secondaryContainer else Color.Transparent)
            .border(1.dp, if (on) colors.secondaryContainer else colors.outline, shape)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (on) {
            Icon(Icons.Default.Check, null, Modifier.size(14.dp), tint = colors.onSecondaryContainer)
            Spacer(Modifier.width(4.dp))
        }
        Text(tag, style = MaterialTheme.typography.labelMedium, color = if (on) colors.onSecondaryContainer else colors.onSurfaceVariant)
    }
}

/** The design's own setting, on, or off, for something the design may or may not have (an outline, a shadow). */
@Composable
fun DesignOnOff(value: Boolean?, modifier: Modifier = Modifier, onChange: (Boolean?) -> Unit) {
    Segmented(listOf(null to "Design's", true to "On", false to "Off"), value, onChange, modifier)
}

/** A small text button with an icon, for a row's secondary action. */
@Composable
fun SmallTextButton(label: String, icon: ImageVector, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = colors.primary)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = colors.primary)
    }
}

/** A small dot marking a setting changed from the card's or the design's default. */
@Composable
fun ChangedDot() {
    Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
}

private val LAYER_ROW = 30.dp
private val TAG_WIDTH = 76.dp
private val TAG_HEIGHT = 24.dp
