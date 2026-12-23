package com.isycat.cardstudio.ui

import java.awt.Rectangle
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Compares the shapes of icons drawn at any size, position and colour: each picture's ink, cropped to its bounds and
 * averaged down to a square of [SIDE] pixels, then the coverage the two have in common over the coverage of either.
 * 1 is the same shape; cardSTUDIO's icon and the sheet's grid score far apart.
 */
object IconMatch {
    /** cardSTUDIO's icon as the exe and the splash carry it (studio-shell's app-icon-128.png). */
    val cardStudio: BufferedImage by lazy {
        checkNotNull(IconMatch::class.java.getResourceAsStream("/app-icon-128.png")) { "app-icon-128.png is not on the classpath" }
            .use(ImageIO::read)
    }

    /**
     * How alike the ink of [a] and [b] is, from 0 to 1: their coverage (alpha, or for [a] what [coverageOfA] says) summed
     * where they overlap over where either has ink, after each is cropped to its ink and averaged down to the same square.
     */
    fun similarity(a: BufferedImage, b: BufferedImage, coverageOfA: (Int) -> Double = ::alpha): Double {
        val first = normalised(a, coverageOfA)
        val second = normalised(b, ::alpha)
        val both = first.indices.sumOf { minOf(first[it], second[it]) }
        val either = first.indices.sumOf { maxOf(first[it], second[it]) }
        return if (either == 0.0) 0.0 else both / either
    }

    /** [argb]'s opacity, from 0 to 1. */
    fun alpha(argb: Int): Double = (argb ushr 24) / 255.0

    /** [image]'s ink as a [SIDE]-pixel square of coverage: its bounds scaled to fit, centred, each pixel the area's mean. */
    private fun normalised(image: BufferedImage, coverage: (Int) -> Double): DoubleArray {
        val ink = inkBounds(image, coverage) ?: return DoubleArray(SIDE * SIDE)
        val width = ink.width
        val height = ink.height
        // Source pixels per square pixel, and where the ink's bounds start on the square, in source pixels.
        val scale = maxOf(width, height).toDouble() / SIDE
        val offsetX = (SIDE * scale - width) / 2
        val offsetY = (SIDE * scale - height) / 2
        val sums = DoubleArray(SIDE * SIDE)
        val weights = DoubleArray(SIDE * SIDE)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val area = Area((x + offsetX) / scale, (y + offsetY) / scale, 1 / scale)
                spread(area, coverage(image.getRGB(ink.x + x, ink.y + y)), sums, weights)
            }
        }
        return DoubleArray(SIDE * SIDE) { if (weights[it] > 0) sums[it] / weights[it] else 0.0 }
    }

    /** The smallest rectangle holding every pixel of [image] whose coverage is at least [INK]; null if none is. */
    private fun inkBounds(image: BufferedImage, coverage: (Int) -> Double): Rectangle? {
        var bounds: Rectangle? = null
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                if (coverage(image.getRGB(x, y)) < INK) continue
                bounds = bounds?.apply { add(Rectangle(x, y, 1, 1)) } ?: Rectangle(x, y, 1, 1)
            }
        }
        return bounds
    }

    /** A source pixel's square on the [SIDE]-pixel square: its top left corner and its side, in square pixels. */
    private class Area(val left: Double, val top: Double, val side: Double)

    /** Adds [value] to each square pixel [area] falls in, by the share of the pixel it covers (a box filter). */
    private fun spread(area: Area, value: Double, sums: DoubleArray, weights: DoubleArray) {
        val right = area.left + area.side
        val bottom = area.top + area.side
        for (sy in floor(area.top).toInt()..minOf(SIDE - 1, ceil(bottom).toInt() - 1)) {
            for (sx in floor(area.left).toInt()..minOf(SIDE - 1, ceil(right).toInt() - 1)) {
                val across = minOf(right, sx + 1.0) - maxOf(area.left, sx.toDouble())
                val down = minOf(bottom, sy + 1.0) - maxOf(area.top, sy.toDouble())
                if (across <= 0 || down <= 0) continue
                sums[sy * SIDE + sx] += value * across * down
                weights[sy * SIDE + sx] += across * down
            }
        }
    }

    // Coverage that counts as ink for the bounds: faint edges of the antialiasing are left out.
    private const val INK = 0.25

    private const val SIDE = 48
}
