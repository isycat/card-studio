@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.cardstudio.modules.entry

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
import kotlin.experimental.ExperimentalNativeApi

/**
 * A view's own drawing in tiles, painted on as many threads as the computer has to spare. A tile painted as it was before
 * has not changed, so the program is not given it again. The program reads the pixels it was given while others are painted,
 * so there are two of each.
 */
internal class Tiles {
    private class Pixels(size: ViewSize) {
        val bitmap = Bitmap()

        init {
            val info = ImageInfo(size.width, size.height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
            check(bitmap.allocPixels(info, info.minRowBytes)) { "no memory for ${size.width} by ${size.height} pixels" }
        }

        val rowBytes = bitmap.rowBytes
        val address: CPointer<ByteVar> =
            checkNotNull(checkNotNull(bitmap.peekPixels()) { "the picture has no pixels" }.addr.toLong().toCPointer())
    }

    private var size: ViewSize? = null
    private var front: Pixels? = null
    private var back: Pixels? = null

    /** The number of the picture that each tile was last painted otherwise in. */
    private var changed = LongArray(0)
    private var empty = BooleanArray(0)

    private fun columns(size: ViewSize) = (size.width + TILE - 1) / TILE
    private fun rows(size: ViewSize) = (size.height + TILE - 1) / TILE

    /** Whether there is a picture of [size]. */
    fun are(size: ViewSize) = front != null && this.size == size

    /** Paints [picture] at [size] as the picture that [number] gives once it is painted, and says whether that is another than before. */
    suspend fun paint(picture: Picture, size: ViewSize, number: () -> Long): Boolean {
        val before = front.takeIf { this.size?.width == size.width && this.size?.height == size.height }
        if (before == null) {
            back?.bitmap?.close()
            back = null
        }
        val into = back ?: Pixels(size).also { back = it }
        val count = columns(size) * rows(size)
        val differs = BooleanArray(count)
        val clear = BooleanArray(count)
        val next = Channel<Int>(count)
        repeat(count) { next.trySend(it) }
        next.close()
        coroutineScope {
            repeat(THREADS) {
                launch(Dispatchers.Default) {
                    val canvas = Canvas(into.bitmap)
                    for (tile in next) {
                        paint(canvas, picture, size, tile)
                        clear[tile] = isClear(into, size, tile)
                        differs[tile] = before == null || !same(into, before, size, tile)
                    }
                    canvas.close()
                }
            }
        }
        if (before == null) {
            front?.bitmap?.close()
            changed = LongArray(count)
        }
        val resized = this.size != size
        this.size = size
        empty = clear
        for (tile in differs.indices) if (differs[tile]) changed[tile] = number()
        back = before
        front = into
        return resized || differs.any { it }
    }

    private fun paint(canvas: Canvas, picture: Picture, size: ViewSize, tile: Int) {
        val saved = canvas.save()
        val (x, y) = corner(size, tile)
        canvas.clipRect(Rect.makeXYWH(x.toFloat(), y.toFloat(), TILE.toFloat(), TILE.toFloat()))
        canvas.clear(0)
        canvas.drawPicture(picture)
        canvas.restoreToCount(saved)
    }

    private fun corner(size: ViewSize, tile: Int) = tile % columns(size) * TILE to tile / columns(size) * TILE
    private fun width(size: ViewSize, x: Int) = minOf(TILE, size.width - x)
    private fun height(size: ViewSize, y: Int) = minOf(TILE, size.height - y)

    private inline fun everyRow(size: ViewSize, tile: Int, row: (offset: Int, bytes: Int, y: Int) -> Boolean): Boolean {
        val (x, y) = corner(size, tile)
        return (y until y + height(size, y)).all { row(x * PIXEL, width(size, x) * PIXEL, it) }
    }

    private fun same(one: Pixels, other: Pixels, size: ViewSize, tile: Int) = everyRow(size, tile) { offset, bytes, y ->
        memcmp(
            one.address + (y.toLong() * one.rowBytes + offset),
            other.address + (y.toLong() * other.rowBytes + offset),
            bytes.convert(),
        ) ==
            0
    }

    /** Each byte of a row is the one before it, and the first is 0. */
    private fun isClear(pixels: Pixels, size: ViewSize, tile: Int) = everyRow(size, tile) { offset, bytes, y ->
        val row = checkNotNull(pixels.address + (y.toLong() * pixels.rowBytes + offset))
        row[0] == 0.toByte() && memcmp(row, row + 1L, (bytes - 1).convert()) == 0
    }

    /** The view as picture [number], for a program that has picture [after]. */
    fun since(after: Long, number: Long, placed: List<ViewPlaced>): ViewPicture {
        val size = checkNotNull(size)
        val pixels = checkNotNull(front)
        val tiles = changed.indices.filter { changed[it] > after }.map { tile ->
            val (x, y) = corner(size, tile)
            val address = if (empty[tile]) 0 else pixels.address.toLong() + y.toLong() * pixels.rowBytes + x * PIXEL
            ViewTile(x, y, width(size, x), height(size, y), address, pixels.rowBytes)
        }
        return ViewPicture(number, size.width, size.height, tiles, placed)
    }

    fun close() {
        front?.bitmap?.close()
        back?.bitmap?.close()
        front = null
        back = null
    }

    private companion object {
        const val TILE = 256
        const val PIXEL = 4
        const val MOST_THREADS = 8

        @OptIn(ExperimentalNativeApi::class)
        val THREADS = Platform.getAvailableProcessors().coerceIn(1, MOST_THREADS)
    }
}
