package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.editor.CardActions
import com.isycat.compose.components.ClassicButtonDefaults
import com.isycat.compose.components.HoverTooltip

/**
 * The button under the Text panel: Send to sheet where there's a sheet, else Export .cscard, with an arrow that opens
 * the other exports. While an export runs it shows what's running. [layers] describes what's sent (for the tooltip),
 * for example "White and Color layers, full size".
 */
@Composable
fun SendToSheetButton(actions: CardActions<*>, layers: String, modifier: Modifier = Modifier) {
    val busy = actions.busy
    val sheet = actions.hasSheet
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        HoverTooltip(
            tooltip = {
                val does = if (sheet) "Adds the card to the end of the sheet" else "Saves the card as a .cscard file for the sheet"
                Tooltip("$does: $layers")
            },
            Modifier.weight(1f),
        ) {
            Button(
                onClick = if (sheet) actions::sendToSheet else actions::exportCardFile,
                enabled = busy == null,
                colors = ClassicButtonDefaults.buttonColors(),
                shape = RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (busy != null) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
                    Text("  $busy")
                } else if (sheet) {
                    Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(20.dp))
                    Text("  Send to sheet")
                } else {
                    Icon(Icons.Default.SaveAlt, null, Modifier.size(20.dp))
                    Text("  Export .cscard")
                }
            }
        }
        ExportMenu(actions, busy)
    }
}

/** The arrow beside the send button: the other ways to export the card. */
@Composable
private fun ExportMenu(actions: CardActions<*>, busy: String?) {
    var open by remember { mutableStateOf(false) }
    Box {
        Button(
            onClick = { open = true },
            enabled = busy == null,
            colors = ClassicButtonDefaults.buttonColors(),
            shape = RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50),
            contentPadding = PaddingValues(horizontal = 8.dp),
            modifier = Modifier.padding(start = 2.dp),
        ) { Icon(Icons.Default.ArrowDropDown, "More ways to export") }
        PopupMenu(expanded = open, onDismissRequest = { open = false }) {
            fun pick(action: () -> Unit) {
                open = false
                action()
            }
            ExportItem("Export .cscard file…", Icons.Default.SaveAlt) { pick(actions::exportCardFile) }
            ExportItem("Export .${actions.cardExtension} file…", Icons.Outlined.Description) { pick(actions::exportCard) }
            if (actions.canCopyLink) ExportItem("Copy link", Icons.Default.Link) { pick(actions::copyLink) }
            ExportItem("Export PNG…", Icons.Outlined.Image) { pick(actions::exportPng) }
            ExportItem("Export .psd file…", Icons.Outlined.Layers) { pick { actions.exportLayered(CardActions.PSDS) } }
            ExportItem("Export .afphoto file…", Icons.Outlined.Layers) { pick { actions.exportLayered(CardActions.AFPHOTOS) } }
        }
    }
}

@Composable
private fun ExportItem(label: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null, Modifier.size(20.dp)) }, onClick = onClick)
}
