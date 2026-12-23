package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.platform.currentTimeMillis

// The panels' sliders, drawn thin to sit in a control row.

/**
 * A slider for a value in [range] with its number typed beside it ([NumberField] in [unit], scaled by [shownScale]: a
 * 0–1 opacity shown as 0–100 %). Drawn thin to sit in a 32dp row; a double-click puts it back to [default].
 */
@Composable
fun SliderField(
    value: Double,
    onChange: (Double) -> Unit,
    range: ClosedFloatingPointRange<Double>,
    modifier: Modifier = Modifier,
    unit: String? = null,
    shownScale: Double = 1.0,
    decimals: Int = 0,
    default: Double? = null,
) {
    Row(modifier.fillMaxWidth().height(ControlHeight), verticalAlignment = Alignment.CenterVertically) {
        CompactSlider(value, onChange, range, Modifier.weight(1f), default)
        Spacer(Modifier.width(10.dp))
        NumberField(
            value * shownScale,
            onChange = { onChange(it / shownScale) },
            modifier = Modifier.width(84.dp),
            unit = unit,
            range = (range.start * shownScale)..(range.endInclusive * shownScale),
            decimals = decimals,
        )
    }
}

/** A thin slider: a track, its filled part and a round thumb, dragged or clicked anywhere along it. */
@Composable
fun CompactSlider(
    value: Double,
    onChange: (Double) -> Unit,
    range: ClosedFloatingPointRange<Double>,
    modifier: Modifier = Modifier,
    default: Double? = null,
) {
    val colors = MaterialTheme.colorScheme
    val change by rememberUpdatedState(onChange)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val span = range.endInclusive - range.start
    val fraction = ((value - range.start) / span).coerceIn(0.0, 1.0).toFloat()
    // The zero of a range that crosses it (a hue turn) is where the fill starts.
    val origin = if (range.start < 0 && range.endInclusive > 0) (-range.start / span).toFloat() else 0f
    Box(
        modifier
            .height(ControlHeight)
            .hoverable(interaction)
            .focusable(interactionSource = interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(range, default) {
                fun valueAt(x: Float): Double =
                    range.start + span * ((x - THUMB_RADIUS_PX) / (size.width - 2 * THUMB_RADIUS_PX)).coerceIn(0f, 1f)
                var lastTap = 0L
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val now = currentTimeMillis()
                    if (default != null && now - lastTap < DOUBLE_CLICK_MS) {
                        change(default)
                        lastTap = 0L
                        return@awaitEachGesture
                    }
                    lastTap = now
                    change(valueAt(down.position.x))
                    drag(down.id) { c ->
                        c.consume()
                        change(valueAt(c.position.x))
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxWidth().height(ControlHeight)) {
            val left = THUMB_RADIUS_PX
            val right = size.width - THUMB_RADIUS_PX
            val y = size.height / 2
            val x = left + (right - left) * fraction
            val zero = left + (right - left) * origin
            drawLine(colors.outlineVariant, Offset(left, y), Offset(right, y), strokeWidth = TRACK_PX, cap = StrokeCap.Round)
            drawLine(colors.primary, Offset(minOf(zero, x), y), Offset(maxOf(zero, x), y), strokeWidth = TRACK_PX, cap = StrokeCap.Round)
            drawCircle(colors.primary, radius = if (hovered) THUMB_RADIUS_PX + 1.5f else THUMB_RADIUS_PX, center = Offset(x, y))
        }
    }
}

private const val THUMB_RADIUS_PX = 7f
private const val TRACK_PX = 4f
private const val DOUBLE_CLICK_MS = 400L
