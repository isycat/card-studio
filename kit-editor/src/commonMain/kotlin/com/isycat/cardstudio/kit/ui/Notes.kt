package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.LocalLabelColumn
import com.isycat.compose.ditto.Text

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
    Text(
        text,
        modifier.padding(start = start),
        Ditto.type.caption,
        if (error) Ditto.colors.error else Ditto.colors.onSurfaceVariant,
        NOTE_LINES,
    )
}

/** Small grey text: counts, explanations. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier) = Text(text, modifier, Ditto.type.caption, Ditto.colors.onSurfaceVariant, NOTE_LINES)

private const val NOTE_LINES = 12
