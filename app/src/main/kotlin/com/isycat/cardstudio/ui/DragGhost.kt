package com.isycat.cardstudio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.round

/**
 * Whatever is being dragged inside the window, drawn above everything else. A dragged item drawn in place is clipped
 * by the scrolling row or card it lives in; drawn here it can go anywhere in the window.
 */
class DragGhost {
    internal var host: LayoutCoordinates? = null

    var content by mutableStateOf<(@Composable () -> Unit)?>(null)
        private set
    var topLeft by mutableStateOf(Offset.Zero)
        private set
    private var start = Offset.Zero

    /** Starts showing [content] where [from] is laid out. */
    fun show(from: LayoutCoordinates?, content: @Composable () -> Unit) {
        val host = host?.takeIf { it.isAttached }
        start = if (host != null && from != null && from.isAttached) host.localPositionOf(from, Offset.Zero) else Offset.Zero
        topLeft = start
        this.content = content
    }

    /** Moves the ghost to [offset] from where it started. */
    fun moveTo(offset: Offset) {
        topLeft = start + offset
    }

    fun hide() {
        content = null
    }
}

val LocalDragGhost = staticCompositionLocalOf { DragGhost() }

/** Provides a [DragGhost] to [content] and draws it on top. */
@Composable
fun DragGhostHost(content: @Composable () -> Unit) {
    val ghost = remember { DragGhost() }
    Box(Modifier.fillMaxSize().onGloballyPositioned { ghost.host = it }) {
        CompositionLocalProvider(LocalDragGhost provides ghost) { content() }
        ghost.content?.let { dragged ->
            Box(
                Modifier.offset { ghost.topLeft.round() }.graphicsLayer {
                    scaleX = DRAG_SCALE
                    scaleY = DRAG_SCALE
                },
            ) { dragged() }
        }
    }
}

private const val DRAG_SCALE = 1.05f
