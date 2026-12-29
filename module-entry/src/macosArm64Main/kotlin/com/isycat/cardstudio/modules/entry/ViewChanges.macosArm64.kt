package com.isycat.cardstudio.modules.entry

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.unit.IntRect
import com.isycat.cardstudio.modules.ViewSize
import org.jetbrains.skia.Canvas as SkiaCanvas

/** Compose for macOS is JetBrains' own, which does not tell what changed. */
internal actual class ViewChanges {
    actual fun draw(canvas: SkiaCanvas, size: ViewSize, draw: (Canvas) -> Unit): List<IntRect>? {
        draw(canvas.asComposeCanvas())
        return null
    }
}
