package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.PopupProperties

/**
 * A dropdown menu that's gone the moment it's closed. Material's DropdownMenu stays on screen while it fades out, and
 * a click in that time (as soon as Escape has closed it, up to about 300 ms) goes to the closing menu, as a click
 * outside it, rather than to what it was aimed at. Every menu of the kit is one of these, in the app and the browser.
 */
@Composable
fun PopupMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: PopupProperties = PopupProperties(focusable = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!expanded) return
    DropdownMenu(expanded = true, onDismissRequest = onDismissRequest, modifier = modifier, properties = properties, content = content)
}
