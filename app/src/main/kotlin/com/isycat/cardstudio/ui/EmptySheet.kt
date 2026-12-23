package com.isycat.cardstudio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import java.io.File

private const val RECENT_SHOWN = 5
private const val DISABLED_ALPHA = 0.38f

/**
 * What the sheet shows before it has any cards: how to add some, with "add" opening the file picker, and the projects
 * opened lately (other than [current]), any of which opens with a click.
 */
@Composable
fun EmptySheet(actions: Actions, current: File?) {
    val colors = MaterialTheme.colorScheme
    val recent = actions.recentProjects.filter { it.absoluteFile != current?.absoluteFile }.take(RECENT_SHOWN)
    val link = TextLinkStyles(SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline))
    val prompt =
        buildAnnotatedString {
            append("Drop, paste or ")
            withLink(LinkAnnotation.Clickable("add", link) { actions.addFromFiles() }) { append("add") }
            append(" card images to start")
        }
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHigh, shadowElevation = 6.dp) {
            Column(Modifier.width(380.dp).padding(vertical = 12.dp)) {
                Text(
                    prompt,
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).pointerHoverIcon(PointerIcon.Default),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                )
                Text(
                    ".cscard card files are added the same way.",
                    Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                if (recent.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(vertical = 10.dp), color = colors.outlineVariant)
                    Text(
                        "Recent projects",
                        Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary,
                    )
                    recent.forEach { file ->
                        RecentProject(file, enabled = true, opening = false) { actions.openRecent(file) }
                    }
                }
            }
        }
    }
}

/** One recent project; dimmed and unclickable unless [enabled], with a spinner in place of its icon while [opening]. */
@Composable
private fun RecentProject(file: File, enabled: Boolean, opening: Boolean, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(enabled = enabled, onClick = onOpen)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .alpha(if (enabled || opening) 1f else DISABLED_ALPHA)
            .testTag("recent-project")
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (opening) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Icon(Icons.Outlined.Description, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        }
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
