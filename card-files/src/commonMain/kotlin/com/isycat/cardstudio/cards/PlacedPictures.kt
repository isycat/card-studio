package com.isycat.cardstudio.cards

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toSkiaRect
import org.jetbrains.skia.Image
import org.jetbrains.skia.SamplingMode
import kotlin.math.roundToInt
import org.jetbrains.skia.Rect as SkiaRect

/** A part of a picture, its corner at [x], [y] of the picture's pixels. An [image]'s pixels never change, and a tile is the same one wherever its picture is. */
class PictureTile(val image: Image, val x: Int, val y: Int)

/**
 * A finished picture in a view, made of [tiles]: its corner is at [left], [top] of the view's pixels, and each of its pixels
 * is [scale] of them wide. Nothing of it shows in [hole], a place in the view.
 */
data class PlacedPicture(val tiles: List<PictureTile>, val left: Float, val top: Float, val scale: Float, val hole: Rect? = null) {
    /** Where a pixel of the picture at [x] across is in the view: a whole pixel, so that tiles meet without a seam. */
    private fun across(x: Int) = (left + x * scale).roundToInt().toFloat()

    private fun down(y: Int) = (top + y * scale).roundToInt().toFloat()

    /** Where [tile] is in the view. */
    fun place(tile: PictureTile) = Rect(across(tile.x), down(tile.y), across(tile.x + tile.image.width), down(tile.y + tile.image.height))

    /** Draws what of it is inside [bounds] of the view: whole tiles, which may reach beyond. */
    fun drawOn(scope: DrawScope, bounds: Rect = Rect(Offset.Zero, scope.size)) {
        val hole = hole ?: return scope.drawTiles(bounds)
        scope.clipRect(hole.left, hole.top, hole.right, hole.bottom, ClipOp.Difference) { drawTiles(bounds) }
    }

    private fun DrawScope.drawTiles(bounds: Rect) = drawIntoCanvas { canvas ->
        for (tile in tiles) {
            val place = place(tile)
            if (!place.overlaps(bounds)) continue
            if (scale == 1f) {
                canvas.nativeCanvas.drawImage(tile.image, place.left, place.top)
            } else {
                val whole = SkiaRect.makeWH(tile.image.width.toFloat(), tile.image.height.toFloat())
                canvas.nativeCanvas.drawImageRect(tile.image, whole, place.toSkiaRect(), SamplingMode.LINEAR, null, true)
            }
        }
    }
}

/**
 * What shows finished pictures under an editor's own drawing, over the whole of its view. An editor that moves a large
 * picture gives it here: then moving it draws nothing and copies nothing of the editor's.
 */
fun interface PictureStage {
    /** Shows [pictures], the lowest first, in place of those before. */
    fun show(pictures: List<PlacedPicture>)
}

/** The program's stage, where an editor is drawn in a program's window; an editor with none draws its pictures itself. */
val LocalPictureStage = staticCompositionLocalOf<PictureStage?> { null }
