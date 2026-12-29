@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.cardstudio.modules.entry

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntRect
import com.isycat.cardstudio.modules.ViewPicture
import com.isycat.cardstudio.modules.ViewPlaced
import com.isycat.cardstudio.modules.ViewSize
import com.isycat.cardstudio.modules.ViewTile
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.plus
import kotlinx.cinterop.toCPointer
import kotlinx.cinterop.toLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Picture
import org.jetbrains.skia.Rect
import platform.posix.memcmp
import platform.posix.memcpy
import kotlin.experimental.ExperimentalNativeApi
import kotlin.math.max
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * A view's own drawing in tiles, painted on as many threads as the computer has to spare. Only what [changed] was told of
 * is painted. A tile painted as it was before has not changed, so the program is not given it again.
 *
 * The tiles nearest the pointer are painted first. When a newer picture waits, the others are left as they are for up to
 * [MOST_BEHIND]: while a number is dragged its field is painted at each step, and the other panels now and then.
 *
 * All but the painting is on the interface's thread.
 */
internal class Tiles {
    /** The pixels of one tile. */
    private class Pixels {
        val bitmap = Bitmap()

        init {
            val info = ImageInfo(TILE, TILE, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
            check(bitmap.allocPixels(info, ROW)) { "no memory for a tile" }
        }

        val canvas = Canvas(bitmap)
        val address: CPointer<ByteVar> =
            checkNotNull(checkNotNull(bitmap.peekPixels()) { "the tile has no pixels" }.addr.toLong().toCPointer())

        fun close() {
            canvas.close()
            bitmap.close()
        }
    }

    /** What a painting of a tile came to: other pixels than before, null where all are clear, or nothing new. */
    private class Outcome(val tile: Int, val differs: Boolean, val pixels: Pixels?)

    private var size: ViewSize? = null

    /** Each tile's pixels, null where it is clear. */
    private var kept = arrayOfNulls<Pixels>(0)

    /** Whether a tile was painted at this size. */
    private var known = BooleanArray(0)

    /** Where in the view each tile is to be painted, null where it shows the newest drawing. */
    private var due = arrayOfNulls<IntRect>(0)

    /** The number of the picture that each tile was last painted otherwise in. */
    private var paintedIn = LongArray(0)

    /** Since when a tile is [due], null while it is not. */
    private var behind = arrayOfNulls<TimeSource.Monotonic.ValueTimeMark>(0)

    /** Pixels to paint into. */
    private val spare = ArrayDeque<Pixels>()

    /** Pixels that show no more, which the program may still read. */
    private val given = ArrayList<Pixels>()

    private fun columns(size: ViewSize) = (size.width + TILE - 1) / TILE
    private fun rows(size: ViewSize) = (size.height + TILE - 1) / TILE

    /** Whether there is a picture of all of [size]. */
    fun are(size: ViewSize) = this.size == size && known.all { it }

    /** The program has read what it was given. */
    fun release() {
        spare += given
        given.clear()
        while (spare.size > MOST_SPARE) spare.removeLast().close()
    }

    /** The newest drawing, of [size], may differ from the one before in [areas], or anywhere for null. */
    fun changed(size: ViewSize, areas: List<IntRect>?) {
        // The first painting of another size paints all of it.
        if (this.size != size) return
        val now = TimeSource.Monotonic.markNow()
        for (area in areas ?: listOf(IntRect(0, 0, size.width, size.height))) {
            for (tile in tilesIn(area, size)) {
                due[tile] = due[tile].with(area.intersect(place(size, tile)))
                if (behind[tile] == null) behind[tile] = now
            }
        }
    }

    /** The tiles that [area] of a view of [size] touches. */
    private fun tilesIn(area: IntRect, size: ViewSize): List<Int> {
        val columns = area.left / TILE..(area.right - 1) / TILE
        return (area.top / TILE..(area.bottom - 1) / TILE).flatMap { row -> columns.map { row * columns(size) + it } }
    }

    private fun IntRect?.with(area: IntRect): IntRect {
        if (this == null) return area
        return IntRect(minOf(left, area.left), minOf(top, area.top), maxOf(right, area.right), maxOf(bottom, area.bottom))
    }

    /**
     * Paints what is due of [picture], the newest drawing, at [size], first what is near [pointer]. The rest is left once a newer picture is [waiting]. Calls
     * [shows] when there is something new to show; that gives the number it shows in.
     */
    suspend fun paintAll(picture: Picture, size: ViewSize, pointer: Offset?, waiting: () -> Boolean, shows: () -> Long) {
        if (this.size != size) resize(size)
        val all = due.indices.filter { !known[it] || due[it] != null }
        val (must, may) = all.sortedBy { distance(size, it, pointer) }.partition { tile ->
            !known[tile] || (behind[tile]?.elapsedNow() ?: Duration.ZERO) > MOST_BEHIND || distance(size, tile, pointer) < NEAR
        }
        paintSome(picture, size, must, { false }, shows)
        paintSome(picture, size, may, waiting, shows)
    }

    private suspend fun paintSome(picture: Picture, size: ViewSize, which: List<Int>, waiting: () -> Boolean, shows: () -> Long) {
        if (which.isEmpty() || waiting()) return
        // A newer drawing adds what it changed while these are painted.
        val areas = due.copyOf()
        val since = behind.copyOf()
        for (tile in which) {
            due[tile] = null
            behind[tile] = null
        }
        val outcomes = outcomes(picture, size, which, areas, waiting)
        for (outcome in outcomes) known[outcome.tile] = true
        for (tile in which - outcomes.mapTo(HashSet()) { it.tile }) {
            due[tile] = areas[tile]?.let { due[tile].with(it) }
            behind[tile] = since[tile]
        }
        val others = outcomes.filter { it.differs }
        if (others.isEmpty()) return
        val number = shows()
        for (other in others) {
            kept[other.tile]?.let { given += it }
            kept[other.tile] = other.pixels
            paintedIn[other.tile] = number
        }
    }

    /** Paints [which] of the tiles on several threads, until a newer picture is [waiting]. */
    private suspend fun outcomes(
        picture: Picture,
        size: ViewSize,
        which: List<Int>,
        areas: Array<IntRect?>,
        waiting: () -> Boolean,
    ): List<Outcome> {
        val left = Channel<Int>(which.size)
        which.forEach { left.trySend(it) }
        left.close()
        val results = Channel<Outcome>(Channel.UNLIMITED)
        val unused = Channel<Pixels>(Channel.UNLIMITED)
        spare.forEach { unused.trySend(it) }
        spare.clear()
        val before = kept.copyOf()
        val was = known.copyOf()
        coroutineScope {
            repeat(minOf(THREADS, which.size)) {
                launch(Dispatchers.Default) {
                    var pixels = unused.tryReceive().getOrNull() ?: Pixels()
                    for (tile in left) {
                        if (waiting()) break
                        val place = place(size, tile)
                        if (was[tile]) {
                            paint(pixels, picture, place, checkNotNull(areas[tile]), before[tile])
                        } else {
                            paint(pixels, picture, place, place, null)
                        }
                        val outcome = compared(tile, pixels, before[tile], was[tile])
                        results.trySend(outcome)
                        if (outcome.pixels != null) pixels = unused.tryReceive().getOrNull() ?: Pixels()
                    }
                    unused.trySend(pixels)
                }
            }
        }
        spare += unused.all()
        return results.all()
    }

    private fun <T : Any> Channel<T>.all(): List<T> = generateSequence { tryReceive().getOrNull() }.toList()

    /** Compares [pixels] just painted with what the [tile] was [before], where that is [known]. */
    private fun compared(tile: Int, pixels: Pixels, before: Pixels?, known: Boolean): Outcome {
        val clear = isClear(pixels)
        val same = known && if (clear) before == null else before != null && same(pixels, before)
        return Outcome(tile, !same, pixels.takeUnless { same || clear })
    }

    private fun resize(size: ViewSize) {
        given += kept.filterNotNull()
        val count = columns(size) * rows(size)
        kept = arrayOfNulls(count)
        known = BooleanArray(count)
        paintedIn = LongArray(count)
        due = arrayOfNulls(count)
        behind = arrayOfNulls(count)
        this.size = size
    }

    /** Paints [area] of [picture] into the tile at [place], which is as [before] elsewhere, or clear for null. */
    private fun paint(into: Pixels, picture: Picture, place: IntRect, area: IntRect, before: Pixels?) {
        val canvas = into.canvas
        if (area == place || before == null) canvas.clear(0) else memcpy(into.address, before.address, (ROW * TILE).convert())
        val saved = canvas.save()
        canvas.translate(-place.left.toFloat(), -place.top.toFloat())
        canvas.clipRect(Rect.makeLTRB(area.left.toFloat(), area.top.toFloat(), area.right.toFloat(), area.bottom.toFloat()))
        canvas.clear(0)
        canvas.drawPicture(picture)
        canvas.restoreToCount(saved)
    }

    private fun place(size: ViewSize, tile: Int): IntRect {
        val (x, y) = corner(size, tile)
        return IntRect(x, y, x + width(size, x), y + height(size, y))
    }

    private fun corner(size: ViewSize, tile: Int) = tile % columns(size) * TILE to tile / columns(size) * TILE
    private fun width(size: ViewSize, x: Int) = minOf(TILE, size.width - x)
    private fun height(size: ViewSize, y: Int) = minOf(TILE, size.height - y)

    /** How far [pointer] is from the tile, in tiles. */
    private fun distance(size: ViewSize, tile: Int, pointer: Offset?): Float {
        if (pointer == null) return NEAR
        val (x, y) = corner(size, tile)
        val across = max(x - pointer.x, pointer.x - (x + TILE))
        val down = max(y - pointer.y, pointer.y - (y + TILE))
        return maxOf(across, down, 0f) / TILE
    }

    private fun same(one: Pixels, other: Pixels) = memcmp(one.address, other.address, (ROW * TILE).convert()) == 0

    /** Each byte is the one before it, and the first is 0. */
    private fun isClear(pixels: Pixels) =
        pixels.address[0] == 0.toByte() && memcmp(pixels.address, pixels.address + 1L, (ROW * TILE - 1).convert()) == 0

    /** The view as picture [number], for a program that has picture [after]. */
    fun since(after: Long, number: Long, placed: List<ViewPlaced>): ViewPicture {
        val size = checkNotNull(size)
        val shown = paintedIn.indices.filter { paintedIn[it] > after }.map { tile ->
            val (x, y) = corner(size, tile)
            ViewTile(x, y, width(size, x), height(size, y), kept[tile]?.address.toLong(), ROW)
        }
        return ViewPicture(number, size.width, size.height, shown, placed)
    }

    fun close() {
        (kept.filterNotNull() + spare + given).forEach { it.close() }
        kept = arrayOfNulls(0)
        spare.clear()
        given.clear()
        size = null
    }

    private companion object {
        const val TILE = 256
        const val ROW = TILE * 4
        const val MOST_THREADS = 8
        const val MOST_SPARE = 64

        /** What is painted of each picture: so many tiles round the pointer. */
        const val NEAR = 0.5f
        val MOST_BEHIND = 100.milliseconds

        @OptIn(ExperimentalNativeApi::class)
        val THREADS = Platform.getAvailableProcessors().coerceIn(1, MOST_THREADS)
    }
}
