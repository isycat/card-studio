package com.isycat.cardstudio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize

/**
 * Where the sheet sits in the preview: [scale] screen pixels per sheet pixel, and [origin], where the page's top-left
 * corner is on screen. While [fitting], the page is refitted whenever the view or the page changes size. The window's
 * shortcuts drive it too (Ctrl+0 fits, Ctrl+plus and Ctrl+minus zoom).
 */
class SheetView {
    var scale by mutableFloatStateOf(0.05f)
        private set
    var origin by mutableStateOf(Offset.Zero)
        private set
    var fitting by mutableStateOf(true)
        private set

    /** The preview's size on screen, in pixels. */
    var size by mutableStateOf(IntSize.Zero)

    /** The page's size in sheet pixels. */
    var page by mutableStateOf(Size.Zero)

    /** Space kept around the page when it's fitted, in screen pixels. */
    var marginPx by mutableFloatStateOf(0f)

    /** Extra space kept left of the page when it's fitted, so the ruler there doesn't cover it. */
    var leftReservePx by mutableFloatStateOf(0f)

    /** Extra space kept above the page when it's fitted, so the controls floating there don't cover it. */
    var topReservePx by mutableFloatStateOf(0f)

    /** Extra space kept under the page when it's fitted, like [topReservePx]. */
    var bottomReservePx by mutableFloatStateOf(0f)

    /** The measuring tape, measuring across the sheet in sheet pixels. */
    val measure = MeasureTool()

    /** Shows the whole page, centred, and keeps it fitted as the view resizes. */
    fun fit() {
        fitting = true
        if (size.width == 0 || size.height == 0 || page.isEmpty()) return
        val width = size.width - 2 * marginPx - leftReservePx
        val height = size.height - 2 * marginPx - topReservePx - bottomReservePx
        scale = minOf(width / page.width, height / page.height).coerceIn(MIN_SCALE, MAX_SCALE)
        origin =
            Offset(
                marginPx + leftReservePx + (width - page.width * scale) / 2,
                marginPx + topReservePx + (height - page.height * scale) / 2,
            )
    }

    /** Zooms by [factor], keeping the sheet point under [focus] (the middle of the view by default) where it is. */
    fun zoom(factor: Float, focus: Offset = centre) {
        val next = (scale * factor).coerceIn(MIN_SCALE, MAX_SCALE)
        origin = focus - (focus - origin) * (next / scale)
        scale = next
        fitting = false
    }

    fun zoomIn() = zoom(STEP)

    fun zoomOut() = zoom(1 / STEP)

    /** One sheet pixel per screen pixel, keeping the middle of the view where it is. */
    fun native() = zoom(1f / scale)

    fun pan(by: Offset) {
        origin += by
        fitting = false
    }

    /** Moves the page so the sheet point [sheet] is in the middle of the view. */
    fun centreOn(sheet: Offset) {
        origin = centre - sheet * scale
        fitting = false
    }

    fun toSheet(point: Offset): Offset = (point - origin) / scale

    fun toScreen(sheet: Offset): Offset = origin + sheet * scale

    /** The part of the sheet that's in view, in sheet pixels (it can reach past the page). */
    val visible: Rect get() = Rect(toSheet(Offset.Zero), toSheet(Offset(size.width.toFloat(), size.height.toFloat())))

    /** True when part of the page is out of view, across or down. */
    val cropped: Boolean
        get() {
            if (size.width == 0 || page.width <= 0f) return false
            val shown = visible
            return shown.left > EDGE || shown.top > EDGE || shown.right < page.width - EDGE || shown.bottom < page.height - EDGE
        }

    private val centre: Offset get() = Offset(size.width / 2f, size.height / 2f)

    companion object {
        const val MIN_SCALE = 0.01f
        const val MAX_SCALE = 4f

        /** One wheel notch. */
        const val WHEEL_STEP = 1.15f

        /** One button press or shortcut. */
        const val STEP = 1.25f

        // Sheet pixels of slack, so rounding never shows the minimap for a page that's really in view.
        private const val EDGE = 1f
    }
}
