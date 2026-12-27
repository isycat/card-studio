package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.roundToInt

/**
 * Where the card sits in the preview: [scale] screen pixels per card unit and [origin], the card's top-left on screen.
 * Until it's zoomed or panned, the card is fitted to the view, and stays fitted as the view or the card changes size.
 */
class PreviewView {
    /** The card's size in card units. */
    var card by mutableStateOf(Size.Zero)

    /** Where in the preview the card is fitted, in screen pixels: the part the panels and controls over it leave free. */
    var room by mutableStateOf(Rect.Zero)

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
        get() = if (room.isEmpty ||
            card.isEmpty()
        ) {
            1f
        } else {
            minOf(room.width / card.width, room.height / card.height).coerceIn(MIN_SCALE, MAX_SCALE)
        }

    private val fitOrigin: Offset
        get() = room.center - Offset(card.width, card.height) * (fitScale / 2)

    fun fit() {
        placed = null
    }

    fun zoom(factor: Float, focus: Offset = room.center) {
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

    /** The zoom as it's shown: 100% is one exported pixel per screen pixel. */
    val percent: Int get() = (scale / exportScale * PERCENT).roundToInt()

    companion object {
        const val MIN_SCALE = 0.01f
        const val MAX_SCALE = 4f
        const val WHEEL_STEP = 1.15f
        const val STEP = 1.25f
        private const val PERCENT = 100
    }
}
