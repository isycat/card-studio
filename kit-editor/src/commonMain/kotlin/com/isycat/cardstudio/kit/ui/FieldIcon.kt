package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.isycat.cardstudio.kit.text.MarkupToken
import kotlin.math.roundToInt

/**
 * A picture shown in place of a token in a text field: a symbol in full colour, or a mark drawn in the text's colour
 * ([tinted]). [aspect] is its width for its height.
 */
@Immutable
class FieldIcon(val image: ImageBitmap, val tinted: Boolean) {
    val aspect: Float = image.width.toFloat() / image.height

    /** [image] as a shared control draws it. */
    val painter: Painter = BitmapPainter(image, filterQuality = FilterQuality.High)

    /** Draws the icon filling [rect], in [tint] if it takes the text's colour. */
    fun draw(scope: DrawScope, rect: Rect, tint: Color) = scope.drawImage(
        image,
        dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
        dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
        colorFilter = if (tinted) ColorFilter.tint(tint) else null,
        filterQuality = FilterQuality.High,
    )
}

/** Which icon a token stands for in a text field: each game's own symbols. */
fun interface TokenIcons {
    /** The icon [token] stands for, or null when it isn't one (it then shows as the text it is). */
    fun resolve(token: MarkupToken): FieldIcon?
}

/** [icon] as a small picture, for pickers and lists: as big as fits in [size], centred. */
@Composable
fun FieldIconImage(icon: FieldIcon, size: Dp, modifier: Modifier = Modifier, tint: Color = Color.Unspecified) {
    Canvas(modifier.size(size)) {
        val w = minOf(this.size.width, this.size.height * icon.aspect)
        val h = w / icon.aspect
        icon.draw(this, Rect(Offset((this.size.width - w) / 2, (this.size.height - h) / 2), Size(w, h)), tint)
    }
}
