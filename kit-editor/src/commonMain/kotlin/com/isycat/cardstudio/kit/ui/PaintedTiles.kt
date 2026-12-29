package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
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

/** How wide and high a part of a finished picture is. */
internal const val TILE = 256
private const val MOST_THREADS = 8

/** What [draw] draws in [area], kept to be painted in parts. */
internal fun recorded(area: IntRect, density: Float, draw: DrawScope.() -> Unit): Picture {
    val recorder = PictureRecorder()
    val bounds = Rect.makeLTRB(area.left.toFloat(), area.top.toFloat(), area.right.toFloat(), area.bottom.toFloat())
    val canvas = recorder.beginRecording(bounds).asComposeCanvas()
    CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, canvas, Size(area.right.toFloat(), area.bottom.toFloat()), draw)
    return recorder.finishRecordingAsPicture().also { recorder.close() }
}

/** The tiles of [picture] with their corners at [corners], painted on as many threads as the computer has to spare. */
internal suspend fun paintedTiles(picture: Picture, corners: List<IntOffset>, wide: Int = TILE, high: Int = TILE): List<PictureTile> {
    val tiles = arrayOfNulls<PictureTile>(corners.size)
    val next = Channel<Int>(corners.size)
    corners.indices.forEach { next.trySend(it) }
    next.close()
    coroutineScope {
        repeat(if (oneThread) 1 else minOf(MOST_THREADS, corners.size)) {
            launch(Dispatchers.Default) {
                for (tile in next) {
                    pause()
                    tiles[tile] = paintedTile(picture, corners[tile], wide, high)
                }
            }
        }
    }
    return tiles.map { checkNotNull(it) }
}

internal fun paintedTile(picture: Picture, corner: IntOffset, wide: Int = TILE, high: Int = TILE): PictureTile {
    val bitmap = Bitmap()
    check(bitmap.allocN32Pixels(wide, high)) { "no memory for $wide by $high pixels" }
    bitmap.erase(0)
    val canvas = Canvas(bitmap)
    canvas.translate(-corner.x.toFloat(), -corner.y.toFloat())
    canvas.drawPicture(picture)
    canvas.close()
    // Unchangeable, its pixels are the picture's: they are not copied.
    bitmap.setImmutable()
    return PictureTile(Image.makeFromBitmap(bitmap).also { bitmap.close() }, corner.x, corner.y)
}

internal fun Collection<PictureTile>.close() = forEach { it.image.close() }

internal fun Image.bytes(): ByteArray = checkNotNull(checkNotNull(peekPixels()) { "a tile has no pixels" }.buffer.bytes)

internal fun Image.samePixels(other: Image) = bytes().contentEquals(other.bytes())

/** How many of the card's pixels one of a [Sketch] is wide. */
internal const val SKETCH = 4

/** A card drawn small, to find where another differs. A change too faint to show here waits until the edit rests. */
internal class Sketch private constructor(private val tiles: Map<IntOffset, ByteArray>) {
    /** Whether the tile at [cell] of the card is as in [other]. */
    fun same(other: Sketch, cell: IntOffset): Boolean = tiles[cell]?.let { its -> other.tiles[cell]?.contentEquals(its) } ?: false

    companion object {
        /** Each tile's sketch reaches a pixel past it, as smoothing does. */
        private const val PAST = 1
        private const val SIDE = TILE / SKETCH

        suspend fun of(picture: Picture, area: IntRect): Sketch {
            val cells = cellsOf(IntRect(area.left * SKETCH, area.top * SKETCH, area.right * SKETCH, area.bottom * SKETCH))
            val corners = cells.map { IntOffset(it.x * SIDE - PAST, it.y * SIDE - PAST) }
            val drawn = paintedTiles(picture, corners, SIDE + 2 * PAST, SIDE + 2 * PAST)
            return Sketch(cells.zip(drawn) { cell, tile -> cell to tile.image.bytes() }.toMap()).also { drawn.close() }
        }
    }
}
