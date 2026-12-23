package com.isycat.cardstudio.kit.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.isycat.cardstudio.kit.platform.MovePointer

/**
 * Dragging rows of a list into a new order: the dragged row follows the pointer over the others, which slide out of
 * its way, and dropping it calls [onMove] with the row's place and its new one (places in the list as shown, top first).
 * Each row is marked with [reorderRow], and what starts a drag with [reorderDrag]: its [DragHandle], and the row itself
 * where dragging it means nothing else.
 */
class ReorderState internal constructor(private val onMove: (from: Int, to: Int) -> Unit) {
    /** The place of the row being dragged, or null. */
    var dragging by mutableStateOf<Int?>(null)
        private set

    /** How far the dragged row has moved from its place, in pixels. */
    var offset by mutableFloatStateOf(0f)
        private set

    private class Bounds(val top: Float, val height: Float) {
        val centre get() = top + height / 2
    }

    private val laidOut = HashMap<Int, Bounds>()

    // Where the rows were when the drag started, so the rows sliding aside don't move the goalposts.
    private var frozen: Map<Int, Bounds> = emptyMap()

    internal fun place(index: Int, top: Float, height: Float) {
        laidOut[index] = Bounds(top, height)
    }

    internal fun forget(count: Int) {
        laidOut.keys.filter { it >= count }.forEach(laidOut::remove)
    }

    internal fun start(index: Int) {
        frozen = laidOut.toMap()
        dragging = index
        offset = 0f
    }

    internal fun drag(by: Float) {
        offset += by
    }

    internal fun drop() {
        val from = dragging ?: return
        val to = target()
        dragging = null
        offset = 0f
        if (to != from) onMove(from, to)
    }

    internal fun cancel() {
        dragging = null
        offset = 0f
    }

    /** Where the dragged row would land now: after every other row whose middle it has passed. */
    fun target(): Int {
        val from = dragging ?: return -1
        val bounds = frozen[from] ?: return from
        val centre = bounds.centre + offset
        return frozen.count { (i, b) -> i != from && b.centre < centre }
    }

    /** How far the row at [index] moves aside for the dragged one: by the dragged row's height and the gap after it. */
    internal fun shiftOf(index: Int): Float {
        val from = dragging ?: return 0f
        if (index == from) return 0f
        val to = target()
        val step = step(from)
        return when {
            from < to && index in from + 1..to -> -step
            to < from && index in to until from -> step
            else -> 0f
        }
    }

    private fun step(from: Int): Float {
        val bounds = frozen[from] ?: return 0f
        frozen[from + 1]?.let { next -> return next.top - bounds.top }
        val gap = frozen[from - 1]?.let { previous -> bounds.top - (previous.top + previous.height) } ?: 0f
        return bounds.height + gap
    }
}

@Composable
fun rememberReorderState(onMove: (from: Int, to: Int) -> Unit): ReorderState {
    val latest by rememberUpdatedState(onMove)
    return remember { ReorderState { from, to -> latest(from, to) } }
}

/**
 * The row at [index] (of [count]) of a list [state] reorders: it reports where it is, follows the pointer while dragged,
 * raised over the others with a shadow in its [shape], and slides aside while another passes it. The row draws its own
 * background, so the rows it passes over don't show through.
 */
@Composable
fun Modifier.reorderRow(state: ReorderState, index: Int, count: Int, shape: Shape = RoundedCornerShape(8.dp)): Modifier {
    val dragged = state.dragging == index
    val shift by animateFloatAsState(state.shiftOf(index), label = "reorder shift")
    val lift = with(LocalDensity.current) { LIFT.toPx() }
    state.forget(count)
    return this
        .onGloballyPositioned { state.place(index, it.positionInParent().y, it.size.height.toFloat()) }
        .zIndex(if (dragged) 1f else 0f)
        .graphicsLayer {
            translationY = if (dragged) state.offset else shift
            shadowElevation = if (dragged) lift else 0f
            this.shape = shape
        }
}

/** Starts dragging the row at [index] of [state]'s list from here, once the pointer has moved a little (a click stays one). */
fun Modifier.reorderDrag(state: ReorderState, index: Int): Modifier = pointerInput(state, index) {
    detectDragGestures(
        onDragStart = { state.start(index) },
        onDragEnd = state::drop,
        onDragCancel = state::cancel,
    ) { change, amount ->
        change.consume()
        state.drag(amount.y)
    }
}

/** The grip a row is dragged by, with the move pointer over it. */
@Composable
fun DragHandle(state: ReorderState, index: Int, modifier: Modifier = Modifier) {
    Hover("Drag to reorder") {
        Icon(
            Icons.Default.DragIndicator,
            "Drag to reorder",
            modifier.size(18.dp).pointerHoverIcon(MovePointer).reorderDrag(state, index),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val LIFT = 8.dp
