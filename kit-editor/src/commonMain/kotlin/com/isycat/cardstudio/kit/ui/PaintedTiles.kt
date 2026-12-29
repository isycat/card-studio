package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.isycat.cardstudio.cards.PictureTile
import com.isycat.cardstudio.kit.platform.oneThread
import com.isycat.cardstudio.kit.platform.pause
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Image
import org.jetbrains.skia.Picture
import org.jetbrains.skia.PictureRecorder
import org.jetbrains.skia.Rect

/** How wide and high a part of a finished picture is: on one thread, what takes less than a frame to paint. */
private val TILE = if (oneThread) 256 else 512
private const val MOST_THREADS = 8

/** What [draw] draws, kept to be painted in parts. */
internal fun recorded(size: IntSize, density: Float, draw: DrawScope.() -> Unit): Picture {
    val recorder = PictureRecorder()
    val canvas = recorder.beginRecording(Rect.makeWH(size.width.toFloat(), size.height.toFloat())).asComposeCanvas()
    CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, canvas, Size(size.width.toFloat(), size.height.toFloat()), draw)
    return recorder.finishRecordingAsPicture().also { recorder.close() }
}

/** [picture] of [size] as tiles, painted on as many threads as the computer has to spare. */
internal suspend fun paintedTiles(picture: Picture, size: IntSize): List<PictureTile> {
    val corners = (0 until size.height step TILE).flatMap { y -> (0 until size.width step TILE).map { x -> x to y } }
    val tiles = arrayOfNulls<PictureTile>(corners.size)
    val next = Channel<Int>(corners.size)
    corners.indices.forEach { next.trySend(it) }
    next.close()
    coroutineScope {
        repeat(if (oneThread) 1 else minOf(MOST_THREADS, corners.size)) {
            launch(Dispatchers.Default) {
                for (tile in next) {
                    pause()
                    tiles[tile] = corners[tile].let { (x, y) -> painted(picture, size, x, y) }
                }
            }
        }
    }
    return tiles.map { checkNotNull(it) }
}

/** [paintedTiles] of a picture that takes no time, painted here. */
internal fun paintedAtOnce(picture: Picture, size: IntSize): List<PictureTile> =
    (0 until size.height step TILE).flatMap { y -> (0 until size.width step TILE).map { x -> painted(picture, size, x, y) } }

private fun painted(picture: Picture, size: IntSize, x: Int, y: Int): PictureTile {
    val bitmap = Bitmap()
    val width = minOf(TILE, size.width - x)
    val height = minOf(TILE, size.height - y)
    check(bitmap.allocN32Pixels(width, height)) { "no memory for $width by $height pixels" }
    bitmap.erase(0)
    val canvas = Canvas(bitmap)
    canvas.translate(-x.toFloat(), -y.toFloat())
    canvas.drawPicture(picture)
    canvas.close()
    // Unchangeable, its pixels are the picture's: they are not copied.
    bitmap.setImmutable()
    return PictureTile(Image.makeFromBitmap(bitmap).also { bitmap.close() }, x, y)
}

internal fun List<PictureTile>.close() = forEach { it.image.close() }
