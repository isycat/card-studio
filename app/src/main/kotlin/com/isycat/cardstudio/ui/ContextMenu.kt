package com.isycat.cardstudio.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round

/**
 * A right-click menu opened at [position] (in the coordinates of the Box this is placed in), or nothing while
 * [position] is null.
 */
@Composable
fun ContextMenu(position: Offset?, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (position == null) return
    Box(Modifier.offset { position.round() }.size(0.dp)) {
        DropdownMenu(expanded = true, onDismissRequest = onDismiss, content = content)
    }
}

/**
 * One entry of a [ContextMenu], denser than Material's 48dp touch rows since this is a desktop app. [shortcut] is the
 * key that does the same, shown at the end.
 */
@Composable
fun MenuItem(
    label: String,
    close: () -> Unit,
    enabled: Boolean = true,
    color: Color = Color.Unspecified,
    leadingIcon: (@Composable () -> Unit)? = null,
    shortcut: String? = null,
    action: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyMedium, color = color) },
        leadingIcon = leadingIcon,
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
        onClick = {
            close()
            action()
        },
        modifier = Modifier.height(MenuItemHeight),
        contentPadding = PaddingValues(horizontal = 12.dp),
    )
}

private val MenuItemHeight = 34.dp

/** A small heading inside a menu, e.g. which card the items below act on. */
@Composable
fun MenuHeading(text: String) {
    Text(
        text,
        Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 2.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}
