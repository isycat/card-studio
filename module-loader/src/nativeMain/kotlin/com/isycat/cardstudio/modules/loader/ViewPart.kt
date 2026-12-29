package com.isycat.cardstudio.modules.loader

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope

/** A part of a view, of which the window draws again only what [changed]. */
internal expect class ViewPart() {
    /** [area] of the view looks otherwise. */
    fun changed(area: Rect)

    /** Has [draw] draw what is inside [bounds], the same at each call but for what changed. */
    fun drawOn(scope: DrawScope, bounds: Rect, draw: DrawScope.() -> Unit)
}
