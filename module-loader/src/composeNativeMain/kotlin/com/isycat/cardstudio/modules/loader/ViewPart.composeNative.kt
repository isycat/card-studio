package com.isycat.cardstudio.modules.loader

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ChangingContent
import androidx.compose.ui.graphics.drawChanging
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas

internal actual class ViewPart {
    private val content = ChangingContent()

    actual fun changed(area: Rect) = content.changed(area)

    actual fun drawOn(scope: DrawScope, bounds: Rect, draw: DrawScope.() -> Unit) = scope.drawIntoCanvas { canvas ->
        canvas.drawChanging(content, bounds, bounds) { scope.draw() }
    }
}
