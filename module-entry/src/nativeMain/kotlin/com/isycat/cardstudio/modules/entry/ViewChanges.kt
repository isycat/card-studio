package com.isycat.cardstudio.modules.entry

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.unit.IntRect
import com.isycat.cardstudio.modules.ViewSize
import org.jetbrains.skia.Canvas as SkiaCanvas

/** Compares each drawing of a view with the one before it. Used on the interface's thread. */
internal expect class ViewChanges() {
    /**
     * Has [draw] draw a view of [size] on [canvas]. Gives where it may look otherwise than the drawing before; null where
     * that is not known, as for the first drawing and the first of another size, so that all of it counts as changed.
     */
    fun draw(canvas: SkiaCanvas, size: ViewSize, draw: (Canvas) -> Unit): List<IntRect>?
}
