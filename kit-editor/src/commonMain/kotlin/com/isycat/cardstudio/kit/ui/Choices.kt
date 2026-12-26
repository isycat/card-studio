package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Choice
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Icon
import com.isycat.compose.ditto.MenuEntry
import com.isycat.compose.ditto.MenuItem
import com.isycat.compose.ditto.Option
import com.isycat.compose.ditto.SegmentedChoice
import com.isycat.compose.ditto.SelectField
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.pressable
import com.isycat.compose.ditto.SwitchRow as DittoSwitchRow

// The panels' choices: segments, lists, switches and print layers.

/** A choice between a few options side by side. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) =
    SegmentedChoice(options.map { (value, name) -> Choice(value, name) }, selected, onSelect, modifier, fill = true)

/** One choice in a [Picker]: its [label], an optional [detail] beside it in the list, and an optional [icon]. */
class PickOption<T>(val value: T, val label: String, val detail: String? = null, val icon: (@Composable () -> Unit)? = null)

/** A choice from a list, with an icon beside each choice where it has one (type symbols). */
@Composable
fun <T> Picker(
    options: List<PickOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Choose",
    enabled: Boolean = true,
) = SelectField(
    options.map { Option(it.value, it.label, detail = it.detail.orEmpty(), picture = it.icon) },
    selected,
    onSelect,
    LocalControlName.current,
    modifier,
    placeholder,
    enabled,
)

/** [options] as a menu's entries, the [selected] one ticked. */
internal fun <T> pickEntries(options: List<PickOption<T>>, selected: T, onSelect: (T) -> Unit): List<MenuEntry> = options.map { option ->
    MenuItem(option.label, checked = option.value == selected, picture = option.icon, detail = option.detail.orEmpty()) {
        onSelect(option.value)
    }
}

/** An on/off setting: its label, and a switch at the right, with [hint] under them. */
@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, hint: String? = null) =
    DittoSwitchRow(label, checked, onChange, modifier, about = hint.orEmpty())

/** [SwitchRow] with [onChange] last, for a trailing lambda. */
@Composable
fun SwitchSetting(label: String, checked: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) =
    SwitchRow(label, checked, onChange, hint = hint)

/** The design's own setting, on, or off, for something the design may or may not have (an outline, a shadow). */
@Composable
fun DesignOnOff(value: Boolean?, modifier: Modifier = Modifier, onChange: (Boolean?) -> Unit) =
    Segmented(listOf(null to "Design's", true to "On", false to "Off"), value, onChange, modifier)

/** One part of the card in [PrintLayersGroup]: its [part] id, its [label], the print layers it's on, and whether that differs from its default. */
class PrintLayerRow(val part: String, val label: String, val tags: List<String>, val changed: Boolean)

/**
 * The Print layers group: under [hint], one row per part of the card, with a toggle for each of [layerTags]. A row
 * that differs from its default is marked with [ChangedDot]; using a row's toggles picks its part in the preview.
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
        Row(Modifier.selectsPart(row.part), Arrangement.spacedBy(Ditto.sizes.gap), Alignment.CenterVertically) {
            Row(Modifier.weight(1f), Arrangement.spacedBy(Ditto.sizes.gap), Alignment.CenterVertically) {
                if (row.changed) ChangedDot()
                Text(row.label, color = Ditto.colors.onSurfaceVariant)
            }
            layerTags.forEach { tag -> TagToggle(tag, tag in row.tags) { onToggle(row, tag) } }
        }
    }
}

/** [tags] with [tag] switched on or off, in the order of [layerTags]. */
fun toggled(tags: List<String>, tag: String, layerTags: List<String>): List<String> = layerTags.filter { (it == tag) != (it in tags) }

/** A print layer tag that's on (filled, ticked) or off, pressed to switch. */
@Composable
fun TagToggle(tag: String, on: Boolean, onClick: () -> Unit) {
    val colors = Ditto.colors
    val ink = if (on) colors.onSecondaryContainer else colors.onSurfaceVariant
    Row(
        Modifier.widthIn(min = TAG_WIDTH).height(ControlHeight)
            .pressable(ControlShape, role = Role.Checkbox, ground = if (on) colors.secondaryContainer else Ditto.raised, onClick = onClick)
            .semantics { toggleableState = ToggleableState(on) },
        Arrangement.spacedBy(TAG_GAP, Alignment.CenterHorizontally),
        Alignment.CenterVertically,
    ) {
        if (on) Icon(DittoIcons.Check, null, size = TAG_TICK, tint = ink)
        Text(tag, style = Ditto.type.label, color = ink)
    }
}

private val TAG_WIDTH = 70.dp
private val TAG_GAP = 4.dp
private val TAG_TICK = 14.dp
