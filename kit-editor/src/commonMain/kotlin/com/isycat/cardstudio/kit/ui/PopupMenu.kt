package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.isycat.compose.ditto.Floating
import com.isycat.compose.ditto.FloatingContent
import com.isycat.compose.ditto.LocalLayers
import com.isycat.compose.ditto.floating

/**
 * [content] on a menu's surface under what it's called in, or over it where there's no room below. It closes on a press
 * beside it, or Escape. One that isn't [focusable] leaves the keyboard where it is: suggestions under a field being typed in.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PopupMenu(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    focusable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val layers = LocalLayers.current
    val gap = with(LocalDensity.current) { GAP.roundToPx() }
    val edge = with(LocalDensity.current) { EDGE.roundToPx() }
    Popup(
        remember(gap, edge) { UnderAnchor(gap, edge) },
        onClose,
        PopupProperties(focusable = focusable, clippingEnabled = false),
        onPreviewKeyEvent = if (focusable) layers.keysThere() else null,
    ) {
        layers.frame {
            FloatingContent {
                Column(
                    modifier.floating(Floating.Menu).heightIn(max = MOST).verticalScroll(rememberScrollState()).padding(PADDING),
                    content = content,
                )
            }
        }
    }
}

/** [gap] under the anchor, or over it where only there it fits, and [edge] within the window's sides. */
private class UnderAnchor(private val gap: Int, private val edge: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val below = anchorBounds.bottom + gap
        val above = anchorBounds.top - gap - popupContentSize.height
        val y = if (below + popupContentSize.height > windowSize.height && above >= 0) above else below
        return IntOffset(
            anchorBounds.left.coerceIn(edge, (windowSize.width - popupContentSize.width - edge).coerceAtLeast(edge)),
            y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)),
        )
    }
}

private val GAP = 4.dp
private val EDGE = 8.dp
private val PADDING = 6.dp
private val MOST = 480.dp
