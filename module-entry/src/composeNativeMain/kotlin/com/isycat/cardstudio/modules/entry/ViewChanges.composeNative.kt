@file:OptIn(InternalComposeUiApi::class)

package com.isycat.cardstudio.modules.entry

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.DrawnPicture
import androidx.compose.ui.graphics.drawnPicture
import androidx.compose.ui.graphics.notesDrawn
import androidx.compose.ui.unit.IntRect
import com.isycat.cardstudio.modules.ViewSize
import org.jetbrains.skia.Canvas as SkiaCanvas

internal actual class ViewChanges {
    private var before: DrawnPicture? = null
    private var shape: ViewSize? = null

    init {
        // A layer drawn before this counts as changed each time.
        notesDrawn = true
    }

    actual fun draw(canvas: SkiaCanvas, size: ViewSize, draw: (Canvas) -> Unit): List<IntRect>? {
        val now = drawnPicture(canvas, draw)
        val areas = before?.takeIf { size == shape }?.let { now.changedSince(it, size.width, size.height) }
        before = now
        shape = size
        return areas
    }
}
