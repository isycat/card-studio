package com.isycat.cardstudio.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.core.Units
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The sheet's measuring tape. While [active], a drag across the sheet measures from where it starts to where it ends,
 * each end snapping to the nearest corner, edge midpoint or centre of a card or the page, or failing that lining up
 * with one of their edges, so a measurement lands exactly. Holding Shift keeps it level or upright. The last
 * measurement stays until the next one, or until the tool is put away. Positions are in sheet pixels.
 */
class MeasureTool {
    var active by mutableStateOf(false)
        private set
    var start by mutableStateOf<Offset?>(null)
        private set
    var end by mutableStateOf<Offset?>(null)
        private set

    /** Where a measurement would start, snapped, while the pointer is over the sheet. */
    var hover by mutableStateOf<Offset?>(null)
        internal set

    fun toggle() {
        active = !active
        if (!active) clear()
    }

    fun clear() {
        start = null
        end = null
        hover = null
    }

    fun begin(at: Offset) {
        start = at
        end = at
    }

    fun extend(to: Offset) {
        end = to
    }
}

/** What a measurement's ends snap to, in sheet pixels: the corners, edge midpoints and centres of [rects]. */
class SnapTargets(rects: List<Rect>) {
    private val points =
        rects.flatMap { r ->
            listOf(r.topLeft, r.topCenter, r.topRight, r.centerLeft, r.center, r.centerRight, r.bottomLeft, r.bottomCenter, r.bottomRight)
        }
    private val xs = rects.flatMap { listOf(it.left, it.center.x, it.right) }
    private val ys = rects.flatMap { listOf(it.top, it.center.y, it.bottom) }

    /**
     * [point] moved onto the nearest snap point within [reach]; failing that, each axis lined up with the nearest edge
     * or centre line within [reach]; failing that, onto the nearest whole pixel.
     */
    fun snap(point: Offset, reach: Float): Offset {
        points.minByOrNull { (it - point).getDistance() }?.takeIf { (it - point).getDistance() <= reach }?.let { return it }
        fun align(lines: List<Float>, value: Float) = lines.minByOrNull { abs(it - value) }?.takeIf { abs(it - value) <= reach }
            ?: value.roundToInt().toFloat()
        return Offset(align(xs, point.x), align(ys, point.y))
    }
}

/** How close, on screen, the pointer has to come to a snap target to be pulled onto it. */
private val SnapReach = 10.dp

/**
 * Lets [tool] take the sheet's left-button drags while it's active: they measure instead of panning, moving or
 * selecting. It sees events after the controls floating on the sheet, so those still work, and before the sheet's own
 * handlers, which find the events used up. Put it last in the sheet's modifiers.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.measuring(tool: MeasureTool, view: SheetView, targets: () -> SnapTargets): Modifier {
    if (!tool.active) return this
    val currentTargets by rememberUpdatedState(targets)
    val reach = with(LocalDensity.current) { SnapReach.toPx() }
    return pointerHoverIcon(PointerIcon.Crosshair).pointerInput(tool, view) {
        var measuring = false
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.first()
                val snapped = currentTargets().snap(view.toSheet(change.position), reach / view.scale)
                // A left press the floating controls didn't take starts a measurement; the rest of it is ours too.
                val starts = event.type == PointerEventType.Press && event.button == PointerButton.Primary && !change.isConsumed
                val ours = starts || measuring
                when {
                    starts -> {
                        measuring = true
                        tool.begin(snapped)
                    }

                    measuring && !event.buttons.isPrimaryPressed -> measuring = false

                    measuring -> {
                        val from = tool.start ?: snapped
                        tool.extend(if (event.keyboardModifiers.isShiftPressed) level(from, snapped) else snapped)
                    }

                    event.type == PointerEventType.Exit -> tool.hover = null

                    else -> tool.hover = snapped
                }
                if (ours) event.changes.forEach { it.consume() }
            }
        }
    }
}

/** [to] moved onto the level or upright line through [from], whichever it's nearer. */
private fun level(from: Offset, to: Offset): Offset {
    val d = to - from
    return if (abs(d.x) >= abs(d.y)) Offset(to.x, from.y) else Offset(from.x, to.y)
}

/** The measurement's length and its two sides, in sheet pixels and in mm. */
fun describeMeasurement(start: Offset, end: Offset): List<String> {
    val d = end - start
    val length = hypot(d.x, d.y)
    val lines = mutableListOf("${mm(length)} mm · ${px(length)} px")
    if (abs(d.x) > 0f && abs(d.y) > 0f) {
        lines += "↔ ${mm(abs(d.x))} mm · ${px(abs(d.x))} px"
        lines += "↕ ${mm(abs(d.y))} mm · ${px(abs(d.y))} px"
    }
    return lines
}

private fun mm(px: Float) = "%.2f".format(Units.pxToMm(px.toDouble()))

private fun px(px: Float) = if (px == px.roundToInt().toFloat()) "${px.roundToInt()}" else "%.1f".format(px)

/**
 * Draws [tool]'s measurement over the sheet: a line between its ends, ticks across them, and its length (and sides,
 * when it runs at an angle) on a label beside it. While there's no measurement under way, the snap point the pointer
 * is on is marked instead.
 */
@Suppress("LongParameterList") // What's drawn, where, and in which colours and type.
fun DrawScope.drawMeasurement(
    tool: MeasureTool,
    view: SheetView,
    color: Color,
    halo: Color,
    label: Color,
    measurer: TextMeasurer,
    style: TextStyle,
) {
    if (!tool.active) return
    val start = tool.start
    val end = tool.end
    val dot = 4.dp.toPx()
    if (start == null || end == null) {
        tool.hover?.let { drawCircle(color, dot, view.toScreen(it), style = Stroke(2.dp.toPx())) }
        return
    }
    val a = view.toScreen(start)
    val b = view.toScreen(end)
    drawLine(halo, a, b, strokeWidth = 4.dp.toPx())
    drawLine(color, a, b, strokeWidth = 2.dp.toPx())
    listOf(a, b).forEach { drawCircle(color, dot, it) }
    val lines = describeMeasurement(start, end)
    val layout = measurer.measure(lines.joinToString("\n"), style)
    val pad = 6.dp.toPx()
    val mid = (a + b) / 2f
    val box = Size(layout.size.width + 2 * pad, layout.size.height + 2 * pad)
    // Beside the line's middle, kept inside the view.
    val at =
        Offset(
            (mid.x + 2 * pad).coerceIn(0f, (size.width - box.width).coerceAtLeast(0f)),
            (mid.y + 2 * pad).coerceIn(0f, (size.height - box.height).coerceAtLeast(0f)),
        )
    drawRoundRect(label, at, box, CornerRadius(pad, pad))
    drawText(layout, topLeft = at + Offset(pad, pad))
}
