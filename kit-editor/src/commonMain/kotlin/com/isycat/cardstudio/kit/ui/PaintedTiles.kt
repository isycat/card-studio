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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Image
import org.jetbrains.skia.Picture
import org.jetbrains.skia.PictureRecorder
import org.jetbrains.skia.RTreeFactory
import org.jetbrains.skia.Rect

/** How wide and high a part of a finished picture is. */
internal const val TILE = 256
private const val MOST_THREADS = 8

/** What [draw] draws in [area], kept to be painted in parts: each part runs only the drawing that touches it. */
internal fun recorded(area: IntRect, density: Float, draw: DrawScope.() -> Unit): Picture {
    val recorder = PictureRecorder()
    val places = RTreeFactory()
    val bounds = Rect.makeLTRB(area.left.toFloat(), area.top.toFloat(), area.right.toFloat(), area.bottom.toFloat())
    val canvas = recorder.beginRecording(bounds, places).asComposeCanvas()
    CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, canvas, Size(area.right.toFloat(), area.bottom.toFloat()), draw)
    return recorder.finishRecordingAsPicture().also {
        recorder.close()
        places.close()
    }
}

/**
 * Paints the tiles of [picture] at [cells] of the grid, in that order, on as many threads as the computer has to spare, for
 * as long as they are [needed]. One that comes out as in [before] is that one. [done] is given them as they are ready, on
 * the caller's thread, and what it is given is its own. Says whether all are painted.
 */
internal suspend fun paintTiles(
    picture: Picture,
    cells: List<IntOffset>,
    before: Map<IntOffset, PictureTile> = emptyMap(),
    needed: () -> Boolean = { true },
    done: (Map<IntOffset, PictureTile>) -> Unit,
): Boolean {
    val left = Channel<IntOffset>(cells.size)
    cells.forEach { left.trySend(it) }
    left.close()
    val ready = Channel<Pair<IntOffset, PictureTile>>(cells.size)
    var count = 0
    try {
        coroutineScope {
            val painters = List(if (oneThread) 1 else minOf(MOST_THREADS, cells.size)) {
                launch(Dispatchers.Default) {
                    for (cell in left) {
                        pause()
                        if (!needed()) break
                        val tile = paintedTile(picture, IntOffset(cell.x * TILE, cell.y * TILE))
                        val same = before[cell]?.takeIf { it.image.samePixels(tile.image) }
                        if (same != null) tile.image.close()
                        ready.trySend(cell to (same ?: tile))
                    }
                }
            }
            launch {
                painters.joinAll()
                ready.close()
            }
            for (first in ready) {
                val more = generateSequence { ready.tryReceive().getOrNull() }
                val tiles = (sequenceOf(first) + more).toMap()
                count += tiles.size
                done(tiles)
            }
        }
    } finally {
        // Those nobody was given.
        generateSequence { ready.tryReceive().getOrNull() }.forEach { (cell, tile) -> if (tile !== before[cell]) tile.image.close() }
    }
    return count == cells.size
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
internal const val SKETCH = 8

/** A card drawn small, to find where another differs. A change too faint to show here waits until the edit rests. */
internal class Sketch private constructor(private val tiles: Map<IntOffset, Long>) {
    /** Whether the tile at [cell] of the card is as in [other]. */
    fun same(other: Sketch, cell: IntOffset): Boolean = tiles[cell]?.let { it == other.tiles[cell] } ?: false

    companion object {
        /** Each tile's sketch reaches a pixel past it, as smoothing does. */
        private const val PAST = 1
        private const val SIDE = TILE / SKETCH
        private const val PIXEL = 4

        /** What [picture], which covers [area] of the card's pixels, comes to: drawn once, a band of tiles on each thread. */
        suspend fun of(picture: Picture, area: IntRect): Sketch {
            val rows = cellsOf(area).groupBy { it.y }.values.toList()
            val bands = rows.chunked((rows.size + THREADS - 1) / THREADS)
            return Sketch(
                coroutineScope { bands.map { band -> async(Dispatchers.Default) { band(picture, band.flatten()) } }.awaitAll() }
                    .fold(HashMap()) { all, some -> all.apply { putAll(some) } },
            )
        }

        private fun band(picture: Picture, cells: List<IntOffset>): Map<IntOffset, Long> {
            val from = cells.first()
            val to = cells.last()
            val wide = (to.x - from.x + 1) * SIDE + 2 * PAST
            val high = (to.y - from.y + 1) * SIDE + 2 * PAST
            val bitmap = Bitmap()
            check(bitmap.allocN32Pixels(wide, high)) { "no memory for $wide by $high pixels" }
            bitmap.erase(0)
            val canvas = Canvas(bitmap)
            canvas.translate((PAST - from.x * SIDE).toFloat(), (PAST - from.y * SIDE).toFloat())
            canvas.scale(1f / SKETCH, 1f / SKETCH)
            canvas.drawPicture(picture)
            canvas.close()
            val pixels = checkNotNull(bitmap.readPixels(bitmap.imageInfo, wide * PIXEL, 0, 0)) { "a sketch has no pixels" }
            bitmap.close()
            return cells.associateWith { pixels.numberOf((it.x - from.x) * SIDE, (it.y - from.y) * SIDE, wide) }
        }

        /** A number for the tile's pixels at [x], [y], which others do not come to. */
        private fun ByteArray.numberOf(x: Int, y: Int, wide: Int): Long {
            var number = FIRST
            for (row in y until y + SIDE + 2 * PAST) {
                val start = (row * wide + x) * PIXEL
                for (at in start until start + (SIDE + 2 * PAST) * PIXEL) number = (number xor this[at].toLong()) * TIMES
            }
            return number
        }

        private const val THREADS = 4
        private const val FIRST = -3750763034362895579L
        private const val TIMES = 1099511628211L
    }
}
