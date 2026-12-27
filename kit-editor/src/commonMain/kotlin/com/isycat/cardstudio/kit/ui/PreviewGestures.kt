package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Two fingers on a card preview zoom it about the point between them and move it as they move, as a phone's photos do.
 * One finger, and the mouse, are left to the preview's own handling (picking, dragging a picture, panning), which can
 * ask [PreviewView.pinched] when its gesture ends, so a pinch doesn't pick what was under the first finger. Put it
 * before the preview's own pointer input, so it sees each event first.
 */
fun Modifier.pinchToZoom(view: PreviewView): Modifier = also { listenForWheelNotches() }.pointerInput(view) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        view.pinched = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                view.pinched = true
                val zoom = event.calculateZoom()
                if (zoom != 1f) view.zoom(zoom, event.calculateCentroid())
                val pan = event.calculatePan()
                if (pan != Offset.Zero) view.pan(pan)
                event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })
    }
}

/** Dragging with the middle button moves the card. */
internal fun Modifier.middleDragPans(view: PreviewView): Modifier = pointerInput(view) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.first()
            val moved = change.position - change.previousPosition
            if (event.type == PointerEventType.Move && event.buttons.isTertiaryPressed && moved != Offset.Zero) {
                view.pan(moved)
                change.consume()
            }
        }
    }
}

/** Whether [this] presses on the preview: the mouse's main button, or a finger or a pen touching it. */
val PointerEvent.isPress: Boolean get() = buttons.isPrimaryPressed || changes.any { it.pressed && it.type != PointerType.Mouse }

/**
 * Where the mouse is over a card preview, for its hover outline: told to [onMove] as it moves, and null when it leaves.
 * A finger has no hover (touching is pressing), so touches are left out.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.mouseHover(onMove: (Offset?) -> Unit): Modifier = onPointerEvent(PointerEventType.Enter) { mouseAt(it)?.let(onMove) }
    .onPointerEvent(PointerEventType.Move) { mouseAt(it)?.let(onMove) }
    .onPointerEvent(PointerEventType.Exit) { onMove(null) }

private fun mouseAt(event: PointerEvent): Offset? = event.changes.first().takeIf { it.type != PointerType.Touch }?.position

/**
 * How far this scroll turns the wheel, in notches as the desktop counts them, down being positive: what the preview's
 * wheel zoom ([PreviewView.WHEEL_STEP] a notch) and the like step by. The browser reports pixels, lines or pages
 * instead, a hundred or so to a notch, and a trackpad many small amounts; there it's made notches, at most one an event,
 * so a notch is a step and a trackpad glides.
 */
expect fun PointerEvent.wheelNotches(): Float

/** Gets [wheelNotches] ready before the first scroll, where it has to listen for them (the browser). */
expect fun listenForWheelNotches()
