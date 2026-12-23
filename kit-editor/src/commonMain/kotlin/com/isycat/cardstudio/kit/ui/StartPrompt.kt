package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.cardstudio.kit.io.nameWithoutExtension
import com.isycat.cardstudio.kit.io.parentFile
import com.isycat.cardstudio.kit.io.path

private const val RECENT_SHOWN = 5

/**
 * What the preview shows over the blank card the editor starts with, the same as cardSTUDIO's empty sheet: how to
 * start, with "load" opening the file picker and "new" starting on the blank card, [opens] (which files load takes),
 * and the cards opened lately, any of which opens with a click.
 */
@Composable
fun StartPrompt(
    recent: List<LocalFile>,
    opens: String,
    onLoad: () -> Unit,
    onNew: () -> Unit,
    onOpenRecent: (LocalFile) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val link = TextLinkStyles(SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline))
    val prompt =
        buildAnnotatedString {
            append("Drop, paste or ")
            withLink(LinkAnnotation.Clickable("load", link) { onLoad() }) { append("load") }
            append(" a card to start, or make a ")
            withLink(LinkAnnotation.Clickable("new", link) { onNew() }) { append("new") }
            append(" one")
        }
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHigh, shadowElevation = 6.dp) {
        Column(Modifier.width(380.dp).padding(vertical = 12.dp)) {
            Text(
                prompt,
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).pointerHoverIcon(PointerIcon.Default),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
            )
            Text(
                opens,
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            val shown = recent.take(RECENT_SHOWN)
            if (shown.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = colors.outlineVariant)
                Text(
                    "Recent cards",
                    Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                )
                shown.forEach { RecentCard(it) { onOpenRecent(it) } }
            }
        }
    }
}

/** One of the recent cards: its name over its folder, opened by a click. [inset] is the space either side of its highlight. */
@Composable
fun RecentCard(file: LocalFile, inset: Dp = 8.dp, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = inset)
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onOpen)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Outlined.Style, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        Column(Modifier.widthIn(min = 0.dp).weight(1f)) {
            Text(file.nameWithoutExtension, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface, maxLines = 1)
            Text(
                file.parentFile?.path.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.StartEllipsis,
            )
        }
    }
}
