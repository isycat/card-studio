package com.isycat.cardstudio.eufymakeexport

import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.plugin.ExportPage
import com.isycat.cardstudio.plugin.ExportTag
import com.isycat.compose.components.ClassicButtonDefaults
import com.isycat.compose.components.Dropdown
import com.isycat.compose.components.DropdownOption
import com.isycat.eufymake.Corner
import com.isycat.eufymake.Material
import com.isycat.eufymake.PrintOrder
import com.isycat.eufymake.PrintQuality
import com.isycat.eufymake.Rotation
import com.isycat.eufymake.TextureInk

/*
 * The export's settings, asked for in cardSTUDIO's dialog. Its controls are drawn like the app's side panel (32dp tall,
 * 6dp corners, a 1dp outline, bodyMedium, labels in a fixed column), so the dialog looks like the rest of the app.
 */

/**
 * Asks how to export [page] (the first page; any others are the same size) and its [tags]: the print settings, where
 * the page goes on the bed and each tag's ink, starting from [initial]. Export closes it with the settings.
 */
@Composable
fun ExportDialog(tags: List<ExportTag>, page: ExportPage, initial: EufyMakeSettings, close: (EufyMakeSettings?) -> Unit) {
    var settings by remember { mutableStateOf(initial) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.testTag("eufymake-dialog"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Export to eufyMake", style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
        Text(
            "Writes an eufyMake Studio project for the E1 with each layer a whole page, bottom first, and opens it.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PrintSection(settings) { settings = it }
            PageSection(page, settings) { settings = it }
            LayerSection(tags, page, settings) { settings = it }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
            TextButton(
                onClick = { settings = EufyMakeSettings.DEFAULT },
                enabled = settings != EufyMakeSettings.DEFAULT,
                colors = ClassicButtonDefaults.textButtonColors(),
            ) {
                Text("Reset to defaults")
            }
            Box(Modifier.weight(1f))
            TextButton(onClick = { close(null) }) { Text("Cancel") }
            Button(onClick = { close(settings) }, Modifier.padding(start = 8.dp).testTag("eufymake-export")) { Text("Export") }
        }
    }
}

@Composable
private fun PrintSection(settings: EufyMakeSettings, onChange: (EufyMakeSettings) -> Unit) {
    Section("Print")
    Setting("Material") {
        Choice(MATERIALS, settings.material, Modifier.weight(1f)) { onChange(settings.copy(material = it)) }
    }
    Setting("Quality") {
        Choice(QUALITIES, settings.quality, Modifier.weight(1f)) { onChange(settings.copy(quality = it)) }
    }
    Setting("Print order") {
        Choice(ORDERS, settings.order, Modifier.weight(1f)) { onChange(settings.copy(order = it)) }
    }
}

/** The page's turn, the bed corner it's measured from and how far in, and whether it then fits on the bed. */
@Composable
private fun PageSection(page: ExportPage, settings: EufyMakeSettings, onChange: (EufyMakeSettings) -> Unit) {
    Section("Page on the bed", Modifier.padding(top = 8.dp))
    Setting("Turned") {
        Choice(ROTATIONS, settings.rotation, Modifier.weight(1f)) { onChange(settings.copy(rotation = it)) }
    }
    Setting("From") {
        Choice(CORNERS, settings.corner, Modifier.weight(1f)) { onChange(settings.copy(corner = it)) }
    }
    val right = settings.corner == Corner.TOP_RIGHT || settings.corner == Corner.BOTTOM_RIGHT
    val bottom = settings.corner == Corner.BOTTOM_LEFT || settings.corner == Corner.BOTTOM_RIGHT
    Setting(if (right) "From right" else "From left") {
        NumberField(settings.xMm, Modifier.weight(1f).testTag("eufymake-x")) { onChange(settings.copy(xMm = it)) }
    }
    Setting(if (bottom) "From bottom" else "From top") {
        NumberField(settings.yMm, Modifier.weight(1f).testTag("eufymake-y")) { onChange(settings.copy(yMm = it)) }
    }
    val (width, height) = EufyMakeExport.footprint(page, settings)
    val bed = EufyMakeExport.BED
    val size = "${width.plain()} × ${height.plain()} mm"
    val bedSize = "${bed.width.millimetres.plain()} × ${bed.height.millimetres.plain()} mm"
    if (EufyMakeExport.fitsBed(page, settings)) {
        Note("The page is $size on the $bedSize bed.")
    } else {
        Note("The page, $size, sticks out of the $bedSize bed: turn it or move it in.", error = true)
    }
}

/** Each tag's ink, bottom first; the depth map's is the raised ink, at the height its white stands for. */
@Composable
private fun LayerSection(tags: List<ExportTag>, page: ExportPage, settings: EufyMakeSettings, onChange: (EufyMakeSettings) -> Unit) {
    Section("Layers, bottom first", Modifier.padding(top = 8.dp))
    tags.forEach { tag ->
        Setting(tag.name) {
            if (tag.kind == ExportTag.Kind.DEPTH) {
                Choice(TEXTURE_INKS, settings.depthInk, Modifier.weight(1f)) { onChange(settings.copy(depthInk = it)) }
            } else {
                Choice(INKS, settings.inkFor(tag), Modifier.weight(1f)) { onChange(settings.withInk(tag, it)) }
            }
        }
        if (tag.kind == ExportTag.Kind.DEPTH) {
            val depthMm = page.sheets.firstOrNull { it.tag.name == tag.name }?.depthMm
            val height = EufyMakeExport.textureHeightMm(depthMm)
            val raised = "Raised ${height.plain()} mm at white"
            val note =
                when {
                    depthMm != null && height > depthMm -> "$raised, eufyMake's lowest, above the layers' ${depthMm.plain()} mm."
                    depthMm != null && height < depthMm -> "$raised, eufyMake's highest, below the layers' ${depthMm.plain()} mm."
                    else -> "$raised, the tallest of the layers' heights."
                }
            Note(note)
        }
    }
}

@Composable
private fun Section(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

/** A labelled row: [label] in the label column, the control filling the rest. */
@Composable
private fun Setting(label: String, content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            Modifier.width(LabelWidth).padding(end = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        content()
    }
}

/** A note under the controls, lined up with them rather than their labels. */
@Composable
private fun Note(text: String, error: Boolean = false) {
    Text(
        text,
        Modifier.padding(start = LabelWidth),
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** compose-lib's dropdown, as the app's side panel draws it. */
@Composable
private fun <T> Choice(options: List<DropdownOption<T>>, selected: T, modifier: Modifier, onSelect: (T) -> Unit) {
    Dropdown(
        options = options,
        selected = selected,
        onSelect = onSelect,
        modifier = modifier.height(ControlHeight),
        colors = ClassicButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        contentPadding = PaddingValues(start = 12.dp, end = 6.dp),
        textStyle = MaterialTheme.typography.bodyMedium,
        shape = ControlShape,
    )
}

/**
 * A distance in mm, typed. It changes as soon as what's typed is a number; anything else is outlined in red and goes
 * back to the last number when the field is left.
 */
@Composable
private fun NumberField(value: Double, modifier: Modifier, onChange: (Double) -> Unit) {
    var text by remember { mutableStateOf(value.plain()) }
    LaunchedEffect(value) { if (text.trim().toDoubleOrNull() != value) text = value.plain() }
    val valid = text.trim().toDoubleOrNull()?.isFinite() == true
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (!focused && !valid) text = value.plain() }
    val colors = MaterialTheme.colorScheme
    val outline =
        when {
            !valid -> colors.error
            focused -> colors.primary
            else -> colors.outline
        }
    BasicTextField(
        value = text,
        onValueChange = {
            text = it
            it.trim().toDoubleOrNull()?.takeIf { mm -> mm.isFinite() }?.let(onChange)
        },
        modifier = modifier,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        interactionSource = interaction,
        decorationBox = { field ->
            Row(
                Modifier.height(ControlHeight).border(1.dp, outline, ControlShape).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) { field() }
                Text("mm", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        },
    )
}

/** A number without a needless ".0", rounded to a hundredth. */
private fun Double.plain(): String {
    val rounded = Math.round(this * PLAIN_SCALE) / PLAIN_SCALE
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toBigDecimal().stripTrailingZeros().toPlainString()
}

private const val PLAIN_SCALE = 100.0
private val ControlHeight = 32.dp
private val ControlShape = RoundedCornerShape(6.dp)
private val LabelWidth = 112.dp

// eufyMake's own names for its menus' choices. Glass is left out: eufyMake only offers it for the rotary attachment.
private val MATERIALS =
    listOf(
        Material.PLASTIC to "Plastic",
        Material.CARDBOARD to "Cardboard",
        Material.WOOD to "Wood",
        Material.ACRYLIC to "Acrylic",
        Material.METAL to "Metal",
        Material.DRAWING_BOARD to "Drawing board",
        Material.CERAMICS to "Ceramics",
        Material.COTTON_CANVAS to "Cotton canvas",
        Material.POLYESTER_CANVAS to "Polyester canvas",
        Material.LINEN_CANVAS to "Linen canvas",
        Material.ARTIFICIAL_LEATHER to "Artificial leather",
        Material.GENUINE_LEATHER to "Genuine leather",
        Material.UNKNOWN to "Unknown",
    ).map { (value, label) -> DropdownOption(value, label) }
private val QUALITIES =
    listOf(PrintQuality.HIGH to "High quality", PrintQuality.STANDARD to "Standard", PrintQuality.DRAFT to "Draft")
        .map { (value, label) -> DropdownOption(value, label) }
private val ORDERS =
    listOf(PrintOrder.SEQUENTIAL to "Sequential print", PrintOrder.COMPOSITE to "Default print")
        .map { (value, label) -> DropdownOption(value, label) }
private val ROTATIONS =
    listOf(
        Rotation.ANTICLOCKWISE to "Anticlockwise, top edge on the left",
        Rotation.CLOCKWISE to "Clockwise, top edge on the right",
        Rotation.NONE to "Upright",
        Rotation.HALF_TURN to "Upside down",
    ).map { (value, label) -> DropdownOption(value, label) }
private val CORNERS =
    listOf(
        Corner.BOTTOM_RIGHT to "Bottom right",
        Corner.BOTTOM_LEFT to "Bottom left",
        Corner.TOP_RIGHT to "Top right",
        Corner.TOP_LEFT to "Top left",
    ).map { (value, label) -> DropdownOption(value, label) }
private val INKS = InkMode.entries.map { DropdownOption(it, it.label) }
private val TEXTURE_INKS =
    listOf(TextureInk.GLOSS to "Gloss raised", TextureInk.COLOR to "Color raised").map { (value, label) -> DropdownOption(value, label) }
