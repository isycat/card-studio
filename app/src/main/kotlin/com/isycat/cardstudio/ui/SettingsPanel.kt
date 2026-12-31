package com.isycat.cardstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.Card
import com.isycat.cardstudio.Measure
import com.isycat.cardstudio.core.Anchor
import com.isycat.cardstudio.core.AxisAnchor
import com.isycat.cardstudio.core.Fill
import com.isycat.cardstudio.core.LayerSettings
import com.isycat.cardstudio.core.LayerTag
import com.isycat.cardstudio.core.PageFrame
import com.isycat.cardstudio.core.SpacingMode
import com.isycat.compose.components.CollapsibleSection
import com.isycat.compose.components.DropdownOption
import com.isycat.compose.components.HoverTooltip
import com.isycat.compose.components.MiddleClickScroll
import com.isycat.compose.components.ScrollHintColumn
import kotlin.math.abs
import kotlin.math.roundToInt
import com.isycat.compose.ditto.Tooltip as KeyedTooltip

private const val CUSTOM = "Custom"

/**
 * The selected cards' size (only while some are selected), then page, layout, processing and layer settings. Scrolls
 * when the window is short, with a fade that says there's more.
 */
@Composable
fun SettingsPanel(state: AppState, modifier: Modifier = Modifier) {
    val background = MaterialTheme.colorScheme.surface
    val selected = state.cards.withIndex().filter { it.value.id in state.selected && it.value.natural != null }
    ScrollHintColumn(modifier.background(background), fadeColor = background, middleClick = MiddleClickScroll.Drag) {
        if (selected.isNotEmpty()) {
            Section(selected.singleOrNull()?.let { "Card ${it.index + 1}" } ?: "${selected.size} cards") {
                CardSizeSection(state, selected.map { it.value })
                val single = selected.singleOrNull()?.value
                if (single != null) {
                    CardLayers(state, single)
                } else {
                    Hint("Select one card to set its layers' opacity, dithering and depth, or set them for every card under Layers.")
                }
            }
            HorizontalDivider()
        }
        Section("Page") { PageSection(state) }
        HorizontalDivider()
        Section("Layout") { LayoutSection(state) }
        HorizontalDivider()
        Section("Processing") { ProcessingSection(state) }
        HorizontalDivider()
        Section("Layers") { TagSection(state) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    CollapsibleSection(
        title = { SectionTitle(title) },
        showDividers = false,
        titlePadding = Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) { content() }
    }
}

@Composable
private fun PageSection(state: AppState) {
    val frame = state.frame
    val landscape = frame.widthMm > frame.heightMm
    SettingRow("Size") {
        PanelDropdown(
            options = (PageFrame.PRESETS.map { it.name } + CUSTOM).map { DropdownOption(it, it) },
            selected = frame.name,
            onSelect = { name ->
                val preset = PageFrame.PRESETS.firstOrNull { it.name == name } ?: PageFrame.custom(frame.widthMm, frame.heightMm)
                state.frame = if (landscape != (preset.widthMm > preset.heightMm)) preset.rotated() else preset
            },
            modifier = Modifier.weight(1f),
        )
    }
    if (frame.name == CUSTOM) {
        SettingRow("Width") { MeasureField(state, Measure.PAGE_WIDTH, Modifier.weight(1f), min = 1.0) }
        SettingRow("Height") { MeasureField(state, Measure.PAGE_HEIGHT, Modifier.weight(1f), min = 1.0) }
    } else {
        SettingHint("${frame.widthMm.plain()} × ${frame.heightMm.plain()} mm")
    }
    SettingRow("Orientation") {
        Segmented(
            options = listOf(false to "portrait", true to "landscape"),
            selected = landscape,
            onSelect = { if (it != landscape) state.rotatePage() },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun LayoutSection(state: AppState) {
    val spacing = state.spacing
    val basis = state.spacingBasis
    SettingRow("Measure") {
        Segmented(
            options = listOf(SpacingMode.PERIOD to "pitch", SpacingMode.BETWEEN to "spacing"),
            selected = spacing.mode,
            onSelect = state::setSpacingMode,
            modifier = Modifier.weight(1f),
        )
    }
    SettingRow("Across") { MeasureField(state, Measure.SPACING_X, Modifier.weight(1f).testTag("spacing-x")) }
    SettingRow("Down") { MeasureField(state, Measure.SPACING_Y, Modifier.weight(1f)) }
    val problem = state.layout?.problem
    when {
        problem != null -> SettingHint(problem, error = true)

        spacing.mode == SpacingMode.PERIOD ->
            SettingHint("Card to card, edge to same edge. ${gaps(spacing.gapXMm(basis), spacing.gapYMm(basis))}")

        else -> {
            val period = spacing.convertedTo(SpacingMode.PERIOD, basis)
            SettingHint("Space between cards; below 0 they overlap. Pitch ${period.xMm.plain()} × ${period.yMm.plain()} mm")
        }
    }
    SettingRow("Position") {
        AnchorPicker(state.anchor, onPick = { state.anchor = it })
        Text(
            state.anchor.describe(),
            Modifier.padding(start = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** What's done to the cards' images as they're laid out: filling the gaps between them. */
@Composable
private fun ProcessingSection(state: AppState) {
    SettingRow("Fill gaps") {
        Switch(
            checked = state.fill != null,
            onCheckedChange = { state.fill = if (it) Fill() else null },
            modifier = Modifier.testTag("fill"),
        )
    }
    if (state.fill != null) {
        SettingRow("Margin") { MeasureField(state, Measure.FILL_MARGIN, Modifier.weight(1f), min = 0.0) }
        SettingHint(
            "Card edges stretch to meet halfway across each gap, and this far past the outer cards, so a cut that drifts still lands on colour.",
        )
    }
}

/** Width and height for the selected [cards], in mm or px, linked by default so a card keeps its proportions. */
@Composable
private fun CardSizeSection(state: AppState, cards: List<Card>) {
    val ids = cards.map { it.id }.toSet()
    val sizes = cards.mapNotNull { it.size }
    var linked by remember { mutableStateOf(true) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingRow("Width") {
                LengthField(sizes.map { it.widthPx }.distinct().singleOrNull(), Modifier.weight(1f).testTag("card-width")) {
                    state.resizeCards(ids, widthPx = it, keepProportions = linked)
                }
            }
            SettingRow("Height") {
                LengthField(sizes.map { it.heightPx }.distinct().singleOrNull(), Modifier.weight(1f)) {
                    state.resizeCards(ids, heightPx = it, keepProportions = linked)
                }
            }
        }
        ProportionLink(linked) { linked = it }
    }
    val resized = cards.count { it.forcedSize != null }
    val size = sizes.distinct().singleOrNull()
    val link = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary))
    val note =
        buildAnnotatedString {
            append(size?.let { "${it.widthPx} × ${it.heightPx} px" } ?: "Different sizes")
            when {
                resized == 0 -> append(if (cards.size == 1) ", its images' own size" else ", their images' own sizes")
                cards.size == 1 -> cards.single().natural?.let { append(", resized from ${it.widthPx} × ${it.heightPx} px") }
                else -> append(", ${if (resized == cards.size) "all" else "$resized of ${cards.size}"} resized")
            }
            if (resized > 0) {
                append(" · ")
                withLink(LinkAnnotation.Clickable("reset", link) { state.resetCardSize(ids) }) { append("reset") }
            }
        }
    Text(
        note,
        Modifier.padding(start = LabelWidth),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The link between width and height: while it's on, changing one changes the other to keep the card's proportions. */
@Composable
private fun ProportionLink(linked: Boolean, onChange: (Boolean) -> Unit) {
    val text = if (linked) "Keeping proportions; click to set width and height separately" else "Click to keep proportions"
    HoverTooltip(tooltip = { Tooltip(text) }) {
        IconButton(onClick = { onChange(!linked) }, modifier = Modifier.padding(start = 4.dp).size(28.dp)) {
            Icon(
                if (linked) Icons.Default.Link else Icons.Default.LinkOff,
                text,
                Modifier.size(18.dp),
                tint = if (linked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Each of [card]'s images, bottom first: its tag, where it came from (a full path that can be selected and copied),
 * and how it's processed as it prints, which follows its tag's settings for every card until it's changed here.
 */
@Composable
private fun CardLayers(state: AppState, card: Card) {
    card.layers.forEachIndexed { index, layer ->
        HorizontalDivider(Modifier.padding(vertical = 2.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TagDot(layer.tag)
            Text(layer.tag.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        }
        SelectionContainer {
            Text(
                layer.image.sourceText,
                Modifier.testTag("source"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LayerSettingsRows(
            layer.tag,
            own = layer.settings,
            inherited = state.settingsFor(layer.tag),
            resetTo = "Use the project's setting",
        ) {
            state.setLayerSettings(card.id, index, it)
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 2.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Hint("Settings changed here are this card's own. The rest follow each tag's settings for every card, under Layers.")
}

/**
 * Opacity, dithering and its dot size, and for a depth map its height, for images tagged [tag]. [own] are the settings
 * made here (on a card's image, or on the tag for every card) and [inherited] what applies where [own] sets nothing:
 * the tag's settings for a card's image, or none for the tag itself, leaving the defaults. A setting made here has a
 * button beside its label to undo it, described by [resetTo], so it follows [inherited] again.
 */
@Composable
private fun LayerSettingsRows(
    tag: LayerTag,
    own: LayerSettings,
    inherited: LayerSettings,
    resetTo: String,
    onChange: (LayerSettings) -> Unit,
) {
    val applied = (own over inherited).applied(tag)
    val fallback = inherited.applied(tag)
    fun reset(set: Any?, value: String) = "$resetTo, $value".takeIf { set != null }
    OwnSettingRow("Opacity", reset(own.opacity, fallback.opacity.percent()), onReset = { onChange(own.copy(opacity = null)) }) {
        Slider(
            value = applied.opacity.toFloat(),
            onValueChange = { onChange(own.copy(opacity = (it * PERCENT).roundToInt() / PERCENT.toDouble())) },
            modifier = Modifier.weight(1f).height(ControlHeight).testTag("opacity"),
        )
        MmField(
            applied.opacity * PERCENT,
            formula = null,
            Modifier.padding(start = 8.dp).width(PercentFieldWidth),
            min = 0.0,
            max = PERCENT.toDouble(),
            unit = "%",
        ) { percent, _ -> onChange(own.copy(opacity = percent / PERCENT)) }
    }
    OwnSettingRow("Dither", reset(own.dither, if (fallback.dither) "on" else "off"), onReset = { onChange(own.copy(dither = null)) }) {
        Switch(checked = applied.dither, onCheckedChange = { onChange(own.copy(dither = it)) }, modifier = Modifier.testTag("dither"))
        if (applied.dither && own.dither == null && inherited.dither == null) {
            Hint("Default for ${tag.name}", Modifier.padding(start = 12.dp))
        }
    }
    if (applied.dither) {
        OwnSettingRow("Dot size", reset(own.ditherDotMm, "${fallback.ditherDotMm.plain()} mm"), onReset = {
            onChange(own.copy(ditherDotMm = null))
        }) {
            MmField(applied.ditherDotMm, formula = null, Modifier.weight(1f), min = LayerSettings.MIN_DOT_MM) { mm, _ ->
                onChange(own.copy(ditherDotMm = mm))
            }
        }
    }
    if (tag == LayerTag.DEPTH) {
        OwnSettingRow("Height", reset(own.depthMm, "${fallback.depthMm.plain()} mm"), onReset = { onChange(own.copy(depthMm = null)) }) {
            MmField(applied.depthMm, formula = null, Modifier.weight(1f), min = 0.0) { mm, _ -> onChange(own.copy(depthMm = mm)) }
        }
    }
}

/** A [SettingRow] for a setting that can follow another's; while it doesn't, [reset] describes the button that makes it. */
@Composable
private fun OwnSettingRow(label: String, reset: String?, onReset: () -> Unit, content: @Composable RowScope.() -> Unit) {
    SettingRow(
        label,
        labelTrailing = reset?.let {
            {
                HoverTooltip(tooltip = { Tooltip(reset) }) {
                    IconButton(onClick = onReset, modifier = Modifier.padding(start = 2.dp).size(22.dp).testTag("reset-$label")) {
                        Icon(Icons.Outlined.RestartAlt, reset, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
        content = content,
    )
}

/** An opacity as a whole percentage, like 60%. */
private fun Double.percent(): String = "${(this * PERCENT).roundToInt()}%"

private const val PERCENT = 100
private val PercentFieldWidth = 84.dp

@Composable
private fun MeasureField(state: AppState, measure: Measure, modifier: Modifier, min: Double = Double.NEGATIVE_INFINITY) {
    MmField(state.mm(measure), state.formula(measure), modifier, min) { mm, formula -> state.setMm(measure, mm, formula) }
}

/** "Gap 3 × 3 mm", "Overlap 60.21 × 3 mm", or "Overlap 60.21 mm across, gap 3 mm down" when the two differ. */
private fun gaps(x: Double, y: Double): String {
    fun word(mm: Double) = if (mm < 0) "overlap" else "gap"
    return if (word(x) == word(y)) {
        "${word(x).replaceFirstChar { it.uppercase() }} ${abs(x).plain()} × ${abs(y).plain()} mm"
    } else {
        "${word(x).replaceFirstChar { it.uppercase() }} ${abs(x).plain()} mm across, ${word(y)} ${abs(y).plain()} mm down"
    }
}

/** "Centred", "Top left", "Bottom"… where the block of cards sits on the page. */
private fun Anchor.describe(): String {
    val v = when (vertical) {
        AxisAnchor.START -> "Top"
        AxisAnchor.CENTER -> ""
        AxisAnchor.END -> "Bottom"
    }
    val h = when (horizontal) {
        AxisAnchor.START -> "left"
        AxisAnchor.CENTER -> ""
        AxisAnchor.END -> "right"
    }
    return when {
        v.isEmpty() && h.isEmpty() -> "Centred"
        v.isEmpty() -> h.replaceFirstChar { it.uppercase() }
        h.isEmpty() -> v
        else -> "$v $h"
    }
}

/** A tiny page with nine spots: click one to put the block of cards there. */
@Composable
private fun AnchorPicker(anchor: Anchor, onPick: (Anchor) -> Unit) {
    val axes = AxisAnchor.entries
    Column(
        Modifier
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
            .padding(4.dp),
    ) {
        axes.forEach { vertical ->
            Row {
                axes.forEach { horizontal ->
                    val spot = Anchor(horizontal, vertical)
                    AnchorSpot(spot.describe(), selected = spot == anchor) { onPick(spot) }
                }
            }
        }
    }
}

@Composable
private fun AnchorSpot(name: String, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val colors = MaterialTheme.colorScheme
    HoverTooltip(tooltip = { Tooltip(name) }) {
        Box(
            Modifier
                .size(20.dp)
                .hoverable(interaction)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            when {
                selected -> Box(Modifier.size(10.dp).background(colors.primary, CircleShape))
                hovered -> Box(Modifier.size(10.dp).border(2.dp, colors.primary, CircleShape))
                else -> Box(Modifier.size(4.dp).background(colors.outline, CircleShape))
            }
        }
    }
}

/**
 * Every tag, with how many cards use it, opening to how its images print on every card. Custom tags can be made here,
 * renamed, and deleted once unused.
 */
@Composable
private fun TagSection(state: AppState) {
    Hint("Each tag is a layer, exported as one PNG of every card's image with that tag. Open a tag to set how it prints on every card.")
    Column {
        state.tags.forEach { tag -> key(tag) { TagRow(state, tag) } }
    }
    NewTagRow(state)
}

@Composable
private fun TagRow(state: AppState, tag: LayerTag) {
    var editing by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val used = state.usage(tag)
    val own = state.settingsFor(tag)
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .height(ControlHeight)
            .clip(ControlShape)
            .hoverable(interaction)
            .then(if (editing) Modifier else Modifier.pointerHoverIcon(PointerIcon.Hand))
            .clickable(enabled = !editing, onClickLabel = if (open) "Hide settings" else "Show settings") { open = !open }
            .testTag("tag-row-${tag.name}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TagDot(tag)
        if (editing) {
            RenameField(tag.name, Modifier.weight(1f)) { name -> if (name == null || state.renameTag(tag, name)) editing = false }
            return@Row
        }
        Text(
            tag.name,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!own.isEmpty) {
            HoverTooltip(tooltip = { Tooltip("Set for every card") }) {
                Icon(Icons.Outlined.Tune, "Set for every card", Modifier.size(16.dp), tint = colors.primary)
            }
        }
        // Custom tags offer rename and delete on hover, in place of the count, so every row's count lines up.
        if (!tag.isBuiltIn && hovered) {
            Row {
                SmallIconButton("Rename", Icons.Outlined.Edit) { editing = true }
                SmallIconButton(if (used == 0) "Delete" else "In use, so it can't be deleted", Icons.Outlined.Delete, enabled = used == 0) {
                    state.deleteTag(tag)
                }
            }
        } else {
            Hint(if (used == 0) "unused" else used.plural("card"))
        }
        Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
    if (open) {
        Surface(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp), shape = ControlShape, color = colors.surfaceContainer) {
            Column(Modifier.padding(10.dp).testTag("tag-settings-${tag.name}"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LayerSettingsRows(tag, own = own, inherited = LayerSettings.NONE, resetTo = "Use the default") {
                    state.setTagSettings(tag, it)
                }
            }
        }
    }
}

@Composable
private fun SmallIconButton(
    tooltip: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    HoverTooltip(tooltip = { Tooltip(tooltip) }) {
        IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(32.dp)) { Icon(icon, tooltip, Modifier.size(18.dp)) }
    }
}

@Composable
private fun NewTagRow(state: AppState) {
    var name by remember { mutableStateOf("") }
    fun create() {
        if (name.isBlank()) return
        val existing = state.tags.firstOrNull { it.sameAs(name) }
        if (existing != null) {
            state.status = "There's already a tag called ${existing.name}"
        } else {
            state.createTag(name)
            name = ""
        }
    }
    PanelField(
        value = name,
        onValueChange = { name = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = "New custom tag",
        onSubmit = ::create,
        onCancel = { name = "" },
    ) {
        KeyedTooltip("Add tag", keys = listOf("Enter")) {
            IconButton(onClick = ::create, enabled = name.isNotBlank(), modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Add, "Add tag", Modifier.size(20.dp))
            }
        }
    }
}

/** Edits a name in place: Enter keeps it ([onDone] with the text), Escape cancels ([onDone] with null). */
@Composable
private fun RenameField(initial: String, modifier: Modifier = Modifier, onDone: (String?) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(modifier) {
        PanelField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.weight(1f).focusRequester(focus),
            onSubmit = { onDone(text) },
            onCancel = { onDone(null) },
        )
        Spacer(Modifier.width(4.dp))
    }
}
