package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/**
 * Where the card sits in the preview: [scale] screen pixels per card unit and [origin], the card's top-left on screen.
 * Until it's zoomed or panned, the card is fitted to the view, and stays fitted as the view or the card changes size.
 */
class PreviewView {
    /** The preview's size on screen, in pixels. */
    var size by mutableStateOf(IntSize.Zero)

    /** The card's size in card units. */
    var card by mutableStateOf(Size.Zero)

    /** Space kept around the card when it's fitted, and above it for the controls floating there, in screen pixels. */
    var marginPx = 0f
    var topReservePx = 0f

    /** Screen pixels per card unit at 100%: one exported pixel per screen pixel. */
    var exportScale by mutableFloatStateOf(1f)

    // The scale and origin chosen by zooming or panning; null while the card is fitted.
    private var placed by mutableStateOf<Pair<Float, Offset>?>(null)

    val fitting: Boolean get() = placed == null

    /** Whether two fingers zoomed or moved the card in the gesture under way, or the last one ([pinchToZoom]). */
    var pinched = false

    val scale: Float get() = placed?.first ?: fitScale

    val origin: Offset get() = placed?.second ?: fitOrigin

    private val fitScale: Float
        get() {
            if (size.width == 0 || card.isEmpty()) return 1f
            val width = size.width - 2 * marginPx
            val height = size.height - 2 * marginPx - 2 * topReservePx
            return minOf(width / card.width, height / card.height).coerceIn(MIN_SCALE, MAX_SCALE)
        }

    private val fitOrigin: Offset
        get() {
            val s = fitScale
            return Offset((size.width - card.width * s) / 2, (size.height - card.height * s) / 2)
        }

    fun fit() {
        placed = null
    }

    fun zoom(factor: Float, focus: Offset = Offset(size.width / 2f, size.height / 2f)) {
        val now = scale
        val next = (now * factor).coerceIn(MIN_SCALE, MAX_SCALE)
        placed = next to focus - (focus - origin) * (next / now)
    }

    fun zoomIn() = zoom(STEP)

    fun zoomOut() = zoom(1 / STEP)

    fun pan(by: Offset) {
        placed = scale to origin + by
    }

    fun toCard(point: Offset): Offset = (point - origin) / scale

    fun toScreen(rect: Rect): Rect = Rect(origin + rect.topLeft * scale, rect.size * scale)

    /** The zoom as cardSTUDIO shows it: 100% is one exported pixel per screen pixel. */
    val percent: Int get() = (scale / exportScale * PERCENT).roundToInt()

    companion object {
        const val MIN_SCALE = 0.01f
        const val MAX_SCALE = 4f
        const val WHEEL_STEP = 1.15f
        const val STEP = 1.25f
        private const val PERCENT = 100
    }
}
