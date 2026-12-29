@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.cardstudio.modules.entry

import androidx.compose.ui.geometry.Offset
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
import platform.posix.memcmp
import kotlin.experimental.ExperimentalNativeApi
import kotlin.math.max
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * A view's own drawing in tiles, painted on as many threads as the computer has to spare. A tile painted as it was before
 * has not changed, so the program is not given it again.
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

    /** The number of the picture that each tile was last painted otherwise in. */
    private var changed = LongArray(0)

    /** Since when a tile is behind the newest picture, null while it is not. */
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

    /**
     * Paints [picture] at [size], first what is near [pointer]. The rest is left once a newer picture is [waiting]. Calls
     * [shows] when there is something new to show; that gives the number it shows in.
     */
    suspend fun paintAll(picture: Picture, size: ViewSize, pointer: Offset?, waiting: () -> Boolean, shows: () -> Long) {
        if (this.size != size) resize(size)
        val now = TimeSource.Monotonic.markNow()
        for (tile in behind.indices) if (behind[tile] == null) behind[tile] = now
        val (must, may) = behind.indices.sortedBy { distance(size, it, pointer) }.partition { tile ->
            !known[tile] || checkNotNull(behind[tile]).elapsedNow() > MOST_BEHIND || distance(size, tile, pointer) < NEAR
        }
        paintSome(picture, size, must, { false }, shows)
        paintSome(picture, size, may, waiting, shows)
    }

    private suspend fun paintSome(picture: Picture, size: ViewSize, which: List<Int>, waiting: () -> Boolean, shows: () -> Long) {
        if (which.isEmpty() || waiting()) return
        val outcomes = outcomes(picture, size, which, waiting)
        for (outcome in outcomes) {
            behind[outcome.tile] = null
            known[outcome.tile] = true
        }
        val others = outcomes.filter { it.differs }
        if (others.isEmpty()) return
        val number = shows()
        for (other in others) {
            kept[other.tile]?.let { given += it }
            kept[other.tile] = other.pixels
            changed[other.tile] = number
        }
    }

    /** Paints [which] of the tiles on several threads, until a newer picture is [waiting]. */
    private suspend fun outcomes(picture: Picture, size: ViewSize, which: List<Int>, waiting: () -> Boolean): List<Outcome> {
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
                        paint(pixels, picture, size, tile)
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
        changed = LongArray(count)
        behind = arrayOfNulls(count)
        this.size = size
    }

    private fun paint(into: Pixels, picture: Picture, size: ViewSize, tile: Int) {
        val saved = into.canvas.save()
        val (x, y) = corner(size, tile)
        into.canvas.clear(0)
        into.canvas.translate(-x.toFloat(), -y.toFloat())
        into.canvas.drawPicture(picture)
        into.canvas.restoreToCount(saved)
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
        val shown = changed.indices.filter { changed[it] > after }.map { tile ->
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
