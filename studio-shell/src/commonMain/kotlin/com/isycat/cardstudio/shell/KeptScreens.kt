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
 * placed nor drawn ([KeptScreen]), so going back to one shows it at once rather than building it again. One that is
 * neither selected nor in [open] is let go. With no [selected] (something else is in front), all are hidden. The
 * [preparing] one is made ready before it's first shown: with no [selected], it's laid out and drawn too, under what is
 * in front, which must cover it and take the pointer.
 */
@Composable
fun <K : Any> KeptScreens(selected: K?, open: Set<K>, preparing: K? = null, content: @Composable (K) -> Unit) {
    val kept = remember { LinkedHashSet<K>() }
    if (selected != null) kept += selected
    if (preparing != null) kept += preparing
    kept.retainAll { it == selected || it == preparing || it in open }
    kept.forEach { k -> key(k) { KeptScreen(k == selected, selected == null && k == preparing) { content(k) } } }
}

/**
 * [content], filling the box while [shown] or [preparing]; otherwise composed and measured only, neither placed nor
 * drawn. One not [shown] can't have the keyboard (a field in it that had it loses it, and none can take it), isn't in the
 * semantics tree, and shows nothing over the window: its tooltips and dialogs wait until it's back ([LocalOnScreen]).
 */
@Composable
fun KeptScreen(shown: Boolean, preparing: Boolean = false, content: @Composable () -> Unit) {
    val place = when {
        shown -> Modifier.fillMaxSize()
        preparing -> Modifier.fillMaxSize().clearAndSetSemantics {}
        else -> Unplaced.clearAndSetSemantics {}
    }
    Box(place.focusProperties { canFocus = shown }) {
        CompositionLocalProvider(LocalOnScreen provides shown, content = content)
    }
}

// Measures what it holds as it will be shown, so showing it measures nothing again, but doesn't place it: nothing of it is
// drawn or under the pointer.
private val Unplaced = Modifier.layout { measurable, constraints ->
    measurable.measure(constraints.copy(minWidth = constraints.maxWidth, minHeight = constraints.maxHeight))
    layout(0, 0) {}
}
