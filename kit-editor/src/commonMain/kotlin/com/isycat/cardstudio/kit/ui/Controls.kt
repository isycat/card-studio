package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Button
import com.isycat.compose.ditto.ButtonKind
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.IconSize
import com.isycat.compose.ditto.LocalLabelColumn
import com.isycat.compose.ditto.MenuEntry
import com.isycat.compose.ditto.MenuItem
import com.isycat.compose.ditto.PropertyRow
import com.isycat.compose.ditto.Text

/*
 * The panels' rows and what stands in them, on the shared ditto parts. A row names its controls (SettingRow), for a
 * screen reader as well.
 */

/** The height of a control in a row. */
val ControlHeight: Dp @Composable get() = Ditto.sizes.control

/** A control's corners. */
val ControlShape = RoundedCornerShape(8.dp)

/** The size of a type symbol or other icon inside a control. */
val ControlIconSize = 18.dp

/** What the row the controls stand in is called: their name to a screen reader. */
internal val LocalControlName = compositionLocalOf { "" }

// Whether rows leave their label out ([Unlabelled]).
private val LocalUnlabelled = staticCompositionLocalOf { false }

/** The rows of [content] without their labels, where a heading over them already names the field: an editor on the card. */
@Composable
fun Unlabelled(content: @Composable () -> Unit) = CompositionLocalProvider(LocalUnlabelled provides true, content = content)

/** A labelled row of a panel: [label] in the label column, the control filling the rest. A right press on it offers [menu]. */
@Composable
fun SettingRow(
    label: String,
    modifier: Modifier = Modifier,
    menu: (() -> List<MenuEntry>)? = null,
    content: @Composable RowScope.() -> Unit,
) = CompositionLocalProvider(LocalControlName provides label) {
    if (LocalUnlabelled.current) {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = content)
    } else {
        PropertyRow(label, modifier, menu = menu, wraps = true, value = content)
    }
}

/** A row's menu that puts its value back to its default, which reads [default]. */
fun backTo(default: String, onBack: () -> Unit): () -> List<MenuEntry> =
    { listOf(MenuItem("Back to $default", KitIcons.Restart, onClick = onBack)) }

/**
 * The heading the controls around are already shown under: an editor's on the card, which names what it edits. A group of
 * the panels shown in it leaves out its own heading when it says the same ([GroupTitle]).
 */
val LocalHeading = staticCompositionLocalOf<String?> { null }

/** A heading inside a panel, for a group of its controls; left out where [LocalHeading] already says it. */
@Composable
fun GroupTitle(text: String, modifier: Modifier = Modifier) {
    if (text != LocalHeading.current) Text(text, modifier.padding(top = 8.dp), Ditto.type.heading, Ditto.colors.primary)
}

/** A note under a control, lined up with the controls rather than their labels. */
@Composable
fun SettingHint(text: String, error: Boolean = false, modifier: Modifier = Modifier) {
    val column = LocalLabelColumn.current?.width ?: Ditto.sizes.label
    val start = if (LocalUnlabelled.current || Ditto.touch) 0.dp else column
    Text(text, modifier.padding(start = start), Ditto.type.caption, if (error) Ditto.colors.error else Ditto.colors.onSurfaceVariant, NOTE_LINES)
}

/** Small grey text: counts, explanations. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, Ditto.type.caption, Ditto.colors.onSurfaceVariant, NOTE_LINES)

/** A small icon button with a tooltip, for a row or a panel's title. */
@Composable
fun SmallIconButton(tooltip: String, icon: ImageVector, enabled: Boolean = true, onClick: () -> Unit) =
    IconButton(icon, tooltip, onClick, size = IconSize.Small, enabled = enabled)

/** A text button with an icon, for a row's secondary action. */
@Composable
fun SmallTextButton(label: String, icon: ImageVector? = null, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Button(label, onClick, modifier, ButtonKind.Text, icon)

/** A button under a list that adds to it ("Add picture…"), with its [icon]. */
@Composable
fun AddButton(label: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Button(label, onClick, modifier, icon = icon)

/** A small dot marking a setting changed from the card's or the design's default. */
@Composable
fun ChangedDot() {
    Box(Modifier.size(DOT).background(Ditto.colors.warning, CircleShape))
}

/** What one of several like things on a card says of itself (an attack, an ability): filled and lifted while it's [picked]. */
@Composable
fun SettingCard(picked: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val ground = if (picked) Ditto.colors.primaryContainer else Ditto.colors.card
    Column(
        modifier.fillMaxWidth().background(ground, RoundedCornerShape(CARD_CORNER)).heightIn(min = ControlHeight).padding(CARD_PADDING),
        verticalArrangement = Arrangement.spacedBy(Ditto.sizes.gap),
    ) { content() }
}

/** The icon that opens a list, at a control's end. */
internal val OpensList: ImageVector get() = DittoIcons.KeyboardArrowDown

private const val NOTE_LINES = 12
private val DOT = 6.dp
private val CARD_CORNER = 12.dp
private val CARD_PADDING = 8.dp
