package com.isycat.cardstudio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

private val MinimapLongSide = 168.dp
private val ScrimOutside = Color.Black.copy(alpha = 0.45f)

/**
 * The whole page in miniature, with the part that's in view outlined, for when the preview is zoomed in past the page's
 * edges. Click or drag in it to move the view there. [drawPage] draws the page with its top-left at the given offset and
 * the given scale (screen pixels per sheet pixel).
 */
@Composable
fun Minimap(view: SheetView, modifier: Modifier = Modifier, drawPage: DrawScope.(origin: Offset, scale: Float) -> Unit) {
    val page = view.page
    if (page.width <= 0f || page.height <= 0f) return
    val longSidePx = with(LocalDensity.current) { MinimapLongSide.toPx() }
    val mapScale = longSidePx / maxOf(page.width, page.height)
    val mapSize =
        with(LocalDensity.current) { Size(page.width * mapScale, page.height * mapScale).let { it.width.toDp() to it.height.toDp() } }
    val accent = MaterialTheme.colorScheme.primary
    OverlaySurface(modifier) {
        Canvas(
            Modifier
                .padding(6.dp)
                .size(mapSize.first, mapSize.second)
                .clipToBounds()
                .pointerHoverIcon(PointerIcon.Hand)
                .pointerInput(view) {
                    // The sheet underneath pans and selects on drags and clicks; everything here is the minimap's.
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        view.centreOn(down.position / mapScale)
                        drag(down.id) { change ->
                            change.consume()
                            view.centreOn(change.position / mapScale)
                        }
                    }
                },
        ) {
            drawPage(Offset.Zero, mapScale)
            val shown = view.visible.let { Rect(it.topLeft * mapScale, it.bottomRight * mapScale) }.intersect(Rect(Offset.Zero, size))
            if (shown.isEmpty) return@Canvas
            // Dim everything outside the view, then outline it.
            drawRect(ScrimOutside, Offset.Zero, Size(size.width, shown.top))
            drawRect(ScrimOutside, Offset(0f, shown.bottom), Size(size.width, size.height - shown.bottom))
            drawRect(ScrimOutside, Offset(0f, shown.top), Size(shown.left, shown.height))
            drawRect(ScrimOutside, Offset(shown.right, shown.top), Size(size.width - shown.right, shown.height))
            drawRect(accent, shown.topLeft, shown.size, style = Stroke(1.5.dp.toPx()))
        }
    }
}
