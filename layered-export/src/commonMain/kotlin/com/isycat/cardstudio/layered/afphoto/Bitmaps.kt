package com.isycat.cardstudio.layered.afphoto

import com.isycat.cardstudio.layered.Rgba
import com.isycat.cardstudio.layered.box

/**
 * Affinity's bitmaps: each channel kept as planar tiles of 256 x 256 bytes in rows, each tile all zero (state 0), all
 * 255 (2) or an archive entry (4), then mip levels, each half the one before (rounding up), down to 16 pixels a side.
 * Pictures here are straight RGBA, 8 bits a channel, interleaved, rows top to bottom.
 */
internal object Bitmaps {
    const val TILE = 256
    const val TILE_BYTES = TILE * TILE
    const val CHANNELS = 4

    const val ZERO = 0
    const val HAD_DATA = 1
    const val FULL = 2
    const val ENTRY = 4

    /** The mip levels Affinity keeps for a [width] x [height] bitmap. */
    fun mipSizes(width: Int, height: Int): List<Pair<Int, Int>> {
        val out = mutableListOf<Pair<Int, Int>>()
        var w = width
        var h = height
        while (maxOf(w, h) > MIP_FLOOR) {
            w = (w + 1) / 2
            h = (h + 1) / 2
            out += w to h
        }
        return out
    }

    /** A mip level's tag: MW, MH, MI or MT, the level as a character, the channel as a digit. */
    fun mipTag(prefix: String, level: Int, channel: Int) = "$prefix${level.toChar()}$channel"

    fun tiles(size: Int) = (size + TILE - 1) / TILE

    /**
     * One mip level from the one before: alpha the rounded mean of each 2 x 2, colour the rounded alpha-weighted mean,
     * the last row and column repeated at an odd edge. This is Affinity's own, exactly.
     */
    fun downsample(picture: Rgba): Rgba {
        val w1 = (picture.width + 1) / 2
        val h1 = (picture.height + 1) / 2
        val out = ByteArray(w1 * h1 * CHANNELS)
        for (y in 0 until h1) {
            for (x in 0 until w1) average(picture, x, y, out, (y * w1 + x) * CHANNELS)
        }
        return Rgba(out, w1, h1)
    }

    /** The 2 x 2 pixels under mip pixel ([x], [y]) averaged into [out] at [o]. */
    private fun average(picture: Rgba, x: Int, y: Int, out: ByteArray, o: Int) {
        val xs = intArrayOf(2 * x, minOf(2 * x + 1, picture.width - 1))
        val ys = intArrayOf(2 * y, minOf(2 * y + 1, picture.height - 1))
        var alphaSum = 0
        val weighted = IntArray(ALPHA)
        for (k in 0 until SAMPLES) {
            val px = xs[k and 1]
            val py = ys[k shr 1]
            val a = picture.at(px, py, ALPHA)
            alphaSum += a
            for (c in 0 until ALPHA) weighted[c] += picture.at(px, py, c) * a
        }
        out[o + ALPHA] = ((alphaSum + 2) shr 2).toByte()
        for (c in 0 until ALPHA) {
            out[o + c] = if (alphaSum > 0) ((2 * weighted[c] + alphaSum) / (2 * alphaSum)).toByte() else 0
        }
    }

    /** Tile ([tx], [ty]) of [channel], zero beyond the picture. */
    fun tile(picture: Rgba, channel: Int, tx: Int, ty: Int): ByteArray {
        val out = ByteArray(TILE_BYTES)
        val x0 = tx * TILE
        val y0 = ty * TILE
        val w = minOf(TILE, picture.width - x0)
        val h = minOf(TILE, picture.height - y0)
        for (row in 0 until h) {
            var i = ((y0 + row) * picture.width + x0) * CHANNELS + channel
            val o = row * TILE
            for (column in 0 until w) {
                out[o + column] = picture.bytes[i]
                i += CHANNELS
            }
        }
        return out
    }

    /** A tile's state, before any mip adjustment: 0 all zero, 2 all 255, 4 anything else. */
    fun state(tile: ByteArray): Int {
        val any = tile.any { it != NONE }
        val full = tile.all { it == ALL }
        return when {
            full -> FULL
            any -> ENTRY
            else -> ZERO
        }
    }

    /** The box (x0, y0, x1, y1) of a tile's bytes that aren't [value], or null when all are. */
    fun boundsWithout(tile: ByteArray, value: Byte): IntArray? = box(TILE, TILE) { x, y -> tile[y * TILE + x] != value }?.toIntArray()

    const val NONE: Byte = 0
    const val ALL: Byte = -1
    private const val ALPHA = 3
    private const val SAMPLES = 4
    private const val MIP_FLOOR = 16
}
