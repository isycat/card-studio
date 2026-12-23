package com.isycat.cardstudio.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.isycat.compose.components.LocalOnScreen

/**
 * Each screen shown since it was opened, by its key: the [selected] one in front and the rest kept composed but neither
 * laid out nor drawn ([KeptScreen]), so going back to one shows it at once rather than building it again. One that is
 * neither selected nor in [open] is let go. With no [selected] (something else is in front), all are hidden.
 */
@Composable
fun <K : Any> KeptScreens(selected: K?, open: Set<K>, content: @Composable (K) -> Unit) {
    val kept = remember { LinkedHashSet<K>() }
    if (selected != null) kept += selected
    kept.retainAll { it == selected || it in open }
    kept.forEach { k -> key(k) { KeptScreen(k == selected) { content(k) } } }
}

/**
 * [content], filling the box while [shown]; otherwise composed only. A hidden one can't have the keyboard (a field in it
 * that had it loses it, and none can take it), isn't in the semantics tree, and shows nothing over the window: its
 * tooltips and dialogs wait until it's back ([LocalOnScreen]).
 */
@Composable
fun KeptScreen(shown: Boolean, content: @Composable () -> Unit) {
    val place = if (shown) Modifier.fillMaxSize() else Unplaced.clearAndSetSemantics {}
    Box(place.focusProperties { canFocus = shown }) {
        CompositionLocalProvider(LocalOnScreen provides shown, content = content)
    }
}

// Neither measures nor places what it holds, so nothing of it is laid out, drawn or under the pointer.
private val Unplaced = Modifier.layout { _, _ -> layout(0, 0) {} }
