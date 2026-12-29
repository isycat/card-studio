package com.isycat.cardstudio.modules.loader

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope

/** A window of macOS is drawn whole each time. */
internal actual class ViewPart {
    actual fun changed(area: Rect) = Unit

    actual fun drawOn(scope: DrawScope, bounds: Rect, draw: DrawScope.() -> Unit) = scope.draw()
}
