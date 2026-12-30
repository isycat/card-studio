package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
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
import com.isycat.compose.ditto.Card
import com.isycat.compose.ditto.CardKind
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.IconSize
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
internal val LocalUnlabelled = staticCompositionLocalOf { false }

/** The rows of [content] without their labels, where a heading over them already names the field: an editor on the card. */
@Composable
fun Unlabelled(content: @Composable () -> Unit) = CompositionLocalProvider(LocalUnlabelled provides true, content = content)

/**
 * A labelled row of a panel: [label] in the label column, the control filling the rest. A right press on it offers [menu].
 * One whose value differs from its default gives that default as [changed], and [onBack] puts it back.
 */
@Composable
fun SettingRow(
    label: String,
    modifier: Modifier = Modifier,
    menu: (() -> List<MenuEntry>)? = null,
    changed: String? = null,
    onBack: () -> Unit = {},
    content: @Composable RowScope.() -> Unit,
) = CompositionLocalProvider(LocalControlName provides label) {
    if (LocalUnlabelled.current) {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = content)
    } else {
        PropertyRow(label, modifier, changed, onBack, menu = menu, wraps = true, value = content)
    }
}

/** A row's menu that puts its value back to its default, which reads [default]. */
fun backTo(default: String, onBack: () -> Unit): () -> List<MenuEntry> =
    { listOf(MenuItem("Back to $default", KitIcons.Restart, onClick = onBack)) }

/** A small icon button with a tooltip, which shows the [keys] that press it, for a row or a panel's title. */
@Composable
fun SmallIconButton(tooltip: String, icon: ImageVector, enabled: Boolean = true, keys: List<String> = emptyList(), onClick: () -> Unit) =
    IconButton(icon, tooltip, onClick, size = IconSize.Small, keys = keys, enabled = enabled)

/** A text button with an icon, for a row's secondary action. */
@Composable
fun SmallTextButton(label: String, icon: ImageVector? = null, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Button(label, onClick, modifier, ButtonKind.Text, icon)

/** A button under a list that adds to it ("Add picture…"), with its [icon]. */
@Composable
fun AddButton(label: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Button(label, onClick, modifier, icon = icon)

/** What one of several like things on a card says of itself (an attack, an ability): outlined while it's [picked]. */
@Composable
fun SettingCard(picked: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Card(modifier.fillMaxWidth(), kind = CardKind.Item, chosen = picked) { content() }
