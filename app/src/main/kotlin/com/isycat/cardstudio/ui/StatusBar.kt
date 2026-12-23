package com.isycat.cardstudio.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.Card
import com.isycat.cardstudio.StatusLine
import com.isycat.cardstudio.core.CardSize
import com.isycat.cardstudio.core.Units
import com.isycat.cardstudio.plugins.PluginLoading
import com.isycat.compose.components.HoverTooltip
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val StatusHeight = 30.dp

/** One piece of the status bar's right-hand side, with an optional tooltip; [error] shows it in the error colour. */
private data class StatusItem(val text: String, val tooltip: String? = null, val error: Boolean = false)

/**
 * The window's bottom edge: what just happened (or export progress) on the left, and sizes on the right, for the
 * selected cards of the project in front, [state], when there are any and its sheet otherwise; none while no project is
 * open.
 */
@Composable
fun StatusBar(state: AppState?, actions: Actions) = StatusBar(
    state,
    actions.state.statusLine,
    actions.exportProgress ?: actions.plugins.loading?.let(::loadingProgress),
)

/** The status bar for [line], [progress] on the left (an export's, or plugins loading), and [state]'s sizes on the right. */
@Composable
fun StatusBar(state: AppState?, line: StatusLine, progress: ExportProgress? = null) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth().height(StatusHeight).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    StatusMessage(line, progress)
                }
                Spacer(Modifier.width(16.dp))
                state?.let(::statusItems).orEmpty().forEachIndexed { index, item ->
                    if (index > 0) VerticalDivider(Modifier.padding(horizontal = 10.dp).height(14.dp))
                    StatusText(item)
                }
            }
        }
    }
}

@Composable
private fun StatusMessage(line: StatusLine, progress: ExportProgress?) {
    if (progress != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                progress.text ?: "Exporting… ${(progress.fraction * PERCENT).roundToInt()}%",
                style = MaterialTheme.typography.bodySmall,
            )
            LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.width(160.dp))
        }
    } else {
        // Each message shows long enough to read, longer the longer it is, then fades.
        val text = line.text.orEmpty()
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(line.count) {
            shown = text.isNotEmpty()
            delay((STATUS_MIN_MS + text.length * STATUS_MS_PER_CHAR).coerceAtMost(STATUS_MAX_MS))
            shown = false
        }
        val alpha by animateFloatAsState(
            if (shown) 1f else 0f,
            tween(if (shown) STATUS_FADE_IN_MS else STATUS_FADE_OUT_MS),
            label = "status",
        )
        HoverTooltip(tooltip = { if (text.isNotEmpty()) Tooltip(text) }) {
            Text(
                text,
                Modifier.graphicsLayer { this.alpha = alpha },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Plugins loading after the window opened, shown like an export's progress: which one, and how far along. */
private fun loadingProgress(loading: PluginLoading) =
    ExportProgress(loading.fraction, "Loading plugins… ${loading.name} (${loading.done + 1} of ${loading.count})")

private const val PERCENT = 100
private const val STATUS_MIN_MS = 4_000L
private const val STATUS_MS_PER_CHAR = 60L
private const val STATUS_MAX_MS = 12_000L
private const val STATUS_FADE_IN_MS = 150
private const val STATUS_FADE_OUT_MS = 800

@Composable
private fun StatusText(item: StatusItem) {
    val text = @Composable {
        Text(
            item.text,
            style = MaterialTheme.typography.bodySmall,
            color = if (item.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
    if (item.tooltip == null) text() else HoverTooltip(tooltip = { Tooltip(item.tooltip) }) { text() }
}

private fun statusItems(state: AppState): List<StatusItem> {
    val scale =
        StatusItem(
            "${Units.DPI.toInt()} DPI",
            "Print scale: ${Units.REFERENCE_PX.toInt()} px = ${Units.REFERENCE_MM} mm",
        )
    val selected = state.cards.withIndex().filter { it.value.id in state.selected }
    val items =
        when {
            selected.size == 1 -> cardItems(selected.single().index, selected.single().value)
            selected.size > 1 -> selectionItems(selected.map { it.value })
            else -> sheetItems(state)
        }
    return items + scale
}

private fun cardItems(index: Int, card: Card): List<StatusItem> {
    val size = card.size ?: return listOf(StatusItem("Card ${index + 1}"), StatusItem("No images"))
    val natural = card.natural ?: size
    val pixels =
        when {
            card.forcedSize != null -> StatusItem(
                "${size.pixels()} (resized)",
                "Its images are ${natural.pixels()}  ·  ${natural.millimetres()}",
            )
            card.layers.map { it.size }.distinct().size > 1 -> StatusItem("${size.pixels()} (largest image)")
            else -> StatusItem(size.pixels())
        }
    return listOf(
        StatusItem("Card ${index + 1}"),
        pixels,
        StatusItem(size.millimetres()),
        StatusItem(card.layers.size.plural("layer")),
    )
}

private fun selectionItems(cards: List<Card>): List<StatusItem> {
    val sizes = cards.mapNotNull { it.size }.distinct()
    val size =
        when (sizes.size) {
            0 -> null
            1 -> StatusItem("${sizes.single().pixels()}  ·  ${sizes.single().millimetres()}")
            else -> StatusItem("${sizes.size} sizes", sizes.joinToString("\n") { "${it.pixels()}  ·  ${it.millimetres()}" })
        }
    return listOfNotNull(StatusItem("${cards.size} cards selected"), size)
}

private fun sheetItems(state: AppState): List<StatusItem> {
    val frame = state.frame
    val page =
        StatusItem("${frame.name} ${frame.widthMm.plain()} × ${frame.heightMm.plain()} mm", "${frame.widthPx} × ${frame.heightPx} px")
    val layout = state.layout ?: return listOf(page)
    layout.problem?.let { return listOf(page, StatusItem(it, error = true)) }
    val sizes = state.cards.mapNotNull { it.size }.groupingBy { it }.eachCount()
    val cards =
        if (sizes.size > 1) {
            StatusItem(
                "${sizes.size} card sizes",
                "Spacing is measured from the largest; smaller cards are centred in its space.\n" +
                    sizes.entries.joinToString("\n") { (size, count) ->
                        "${size.pixels()}  ·  ${size.millimetres()}  (${count.plural("card")})"
                    },
            )
        } else {
            StatusItem("Cards ${layout.slot.millimetres()}", layout.slot.pixels())
        }
    return listOf(
        page,
        cards,
        StatusItem("${state.cards.size.plural("card")} on ${layout.pageCount.plural("page")}"),
    )
}

private fun CardSize.pixels() = "$widthPx × $heightPx px"

private fun CardSize.millimetres() = "${Units.simplestMm(widthPx).plain()} × ${Units.simplestMm(heightPx).plain()} mm"

/**
 * The dialog an exporter asked for, on the app's dialog surface: the exporter's content supplies the title, fields and
 * buttons. Clicking outside it or Escape cancels it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportDialogHost(dialog: ExportDialog) {
    BasicAlertDialog(onDismissRequest = { dialog.close(null) }) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 12.dp,
        ) {
            Column(Modifier.widthIn(min = 360.dp, max = 560.dp).padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 20.dp)) {
                dialog.content(dialog.close)
            }
        }
    }
}
