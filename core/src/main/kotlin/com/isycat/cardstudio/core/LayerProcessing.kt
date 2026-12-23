package com.isycat.cardstudio.core

import kotlinx.serialization.Serializable
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import kotlin.math.roundToInt

/**
 * How a layer's image is processed before it prints: how opaque it is, whether its tones become dots ([dither]) and how
 * big the dots are, and for a depth map, how tall white stands. Set for a whole project per tag, and for each card's
 * layer, where a setting left null follows the project's (see [over]); what neither sets is at its default (see
 * [applied]). Saved in projects and card files, leaving out what's not set.
 */
@Serializable
data class LayerSettings(
    val opacity: Double? = null,
    val dither: Boolean? = null,
    val ditherDotMm: Double? = null,
    val depthMm: Double? = null,
) {
    val isEmpty: Boolean get() = this == NONE

    /** These settings with what they leave unset taken from [base]: a card's layer over its tag's settings. */
    infix fun over(base: LayerSettings): LayerSettings = LayerSettings(
        opacity = opacity ?: base.opacity,
        dither = dither ?: base.dither,
        ditherDotMm = ditherDotMm ?: base.ditherDotMm,
        depthMm = depthMm ?: base.depthMm,
    )

    /** What these settings come to for a layer with [tag], with what they leave unset at its default. */
    fun applied(tag: LayerTag): AppliedSettings = AppliedSettings(
        opacity = opacity ?: DEFAULT_OPACITY,
        dither = dither ?: ditheredByDefault(tag),
        ditherDotMm = ditherDotMm ?: DEFAULT_DOT_MM,
        depthMm = depthMm ?: DEFAULT_DEPTH_MM,
    )

    /** These settings, or null when they set nothing, which is how files leave them out. */
    fun orNull(): LayerSettings? = takeUnless { it.isEmpty }

    companion object {
        const val DEFAULT_OPACITY = 1.0

        /** Dots of 0.1 mm: fine enough to read as a tone at arm's length, coarse enough for ink to hold each one. */
        const val DEFAULT_DOT_MM = 0.1

        /** The smallest dot a setting can ask for, about one pixel at the print resolution. */
        const val MIN_DOT_MM = 0.02
        const val DEFAULT_DEPTH_MM = 0.3

        /** Settings that set nothing, so everything follows the project's settings or the defaults. */
        val NONE = LayerSettings()

        /** Whether a layer with [tag] is dithered when nothing says otherwise: white is, since it prints solid. */
        fun ditheredByDefault(tag: LayerTag): Boolean = tag == LayerTag.WHITE
    }
}

/** [LayerSettings] with every setting decided, as a layer prints with them. */
data class AppliedSettings(val opacity: Double, val dither: Boolean, val ditherDotMm: Double, val depthMm: Double) {
    /**
     * What's done to the pixels of a layer with [tag]. A depth map is darkened in proportion to its height against
     * [tallestDepthMm], the tallest depth map's on the same sheet, so white stands for that height.
     */
    fun processing(tag: LayerTag, tallestDepthMm: Double? = null): Processing = Processing(
        opacity = opacity.coerceIn(0.0, 1.0),
        ditherDotMm = ditherDotMm.takeIf { dither },
        brightness = if (tag == LayerTag.DEPTH && tallestDepthMm != null && tallestDepthMm > 0) {
            (depthMm / tallestDepthMm).coerceIn(0.0, 1.0)
        } else {
            1.0
        },
    )
}

/**
 * What's done to an image once it's at its printed size: its alpha scaled by [opacity], its colour by [brightness],
 * then, with [ditherDotMm], its coverage turned into whole dots of that size.
 */
data class Processing(val opacity: Double = 1.0, val ditherDotMm: Double? = null, val brightness: Double = 1.0) {
    val isNone: Boolean get() = opacity >= 1.0 && ditherDotMm == null && brightness >= 1.0

    companion object {
        val NONE = Processing()
    }
}

/** Applies [Processing] to an image's pixels. */
object LayerProcessing {
    /** [image] processed, as a new ARGB image; [image] itself is left as it is. */
    fun process(image: BufferedImage, processing: Processing, pxPerMm: Double = Units.PX_PER_MM): BufferedImage {
        val copy = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_ARGB)
        copy.createGraphics().apply {
            drawImage(image, 0, 0, null)
            dispose()
        }
        processInPlace(copy, processing, pxPerMm)
        return copy
    }

    /** Processes [image], which must be [BufferedImage.TYPE_INT_ARGB], in place. */
    fun processInPlace(image: BufferedImage, processing: Processing, pxPerMm: Double = Units.PX_PER_MM) {
        require(image.type == BufferedImage.TYPE_INT_ARGB) { "Only ARGB images are processed in place" }
        if (processing.isNone) return
        val pixels = (image.raster.dataBuffer as DataBufferInt).data
        tone(pixels, processing.opacity, processing.brightness)
        processing.ditherDotMm?.let { dither(Dots(pixels, image.width, image.height, dotPx(it, pxPerMm))) }
    }

    /** How many pixels across a dot of [dotMm] is. */
    fun dotPx(dotMm: Double, pxPerMm: Double = Units.PX_PER_MM): Int = (dotMm * pxPerMm).roundToInt().coerceAtLeast(1)

    private fun tone(pixels: IntArray, opacity: Double, brightness: Double) {
        if (opacity >= 1.0 && brightness >= 1.0) return
        for (i in pixels.indices) {
            val argb = pixels[i]
            pixels[i] = argb(
                (alpha(argb) * opacity).roundToInt(),
                (red(argb) * brightness).roundToInt(),
                (green(argb) * brightness).roundToInt(),
                (blue(argb) * brightness).roundToInt(),
            )
        }
    }

    /**
     * Turns the image into [dots], each either solid or clear, by error diffusion over each dot's share of coverage, so
     * a part 30% opaque prints about 30% of its dots. A dot takes the colour under it. Wholly clear dots stay clear and
     * wholly solid ones stay solid, so edges and solid areas keep their shape and dithering never puts ink where there
     * was none.
     */
    private fun dither(dots: Dots) {
        val diffusion = Diffusion(dots.columns)
        for (row in 0 until dots.rows) {
            // Serpentine: every other row runs right to left, so the error doesn't drift one way into streaks.
            val forward = row % 2 == 0
            for (step in 0 until dots.columns) {
                val column = if (forward) step else dots.columns - 1 - step
                val dot = dots.read(column, row)
                val on =
                    when {
                        dot.coverage <= 0.0 -> false
                        dot.coverage >= 1.0 -> true
                        else -> diffusion.decide(column, dot.coverage, forward)
                    }
                dots.write(column, row, if (on) argb(OPAQUE, red(dot.rgb), green(dot.rgb), blue(dot.rgb)) else 0)
            }
            diffusion.nextRow()
        }
    }
}

/** Floyd–Steinberg error diffusion along rows of [columns] dots. */
private class Diffusion(columns: Int) {
    // Error carried to this row's dots and the next row's, with a spare dot at each end so neighbours need no checks.
    private var here = DoubleArray(columns + 2)
    private var next = DoubleArray(columns + 2)

    /** Whether the dot in [column] is on, for [coverage] plus the error carried to it, passing on what's left over. */
    fun decide(column: Int, coverage: Double, forward: Boolean): Boolean {
        val slot = column + 1
        val ahead = if (forward) slot + 1 else slot - 1
        val behind = if (forward) slot - 1 else slot + 1
        val value = coverage + here[slot]
        val on = value >= HALF
        val error = value - if (on) 1.0 else 0.0
        here[ahead] += error * AHEAD
        next[behind] += error * BELOW_BEHIND
        next[slot] += error * BELOW
        next[ahead] += error * BELOW_AHEAD
        return on
    }

    fun nextRow() {
        here = next.also { next = here }
        next.fill(0.0)
    }

    private companion object {
        const val HALF = 0.5

        // Floyd–Steinberg's shares of a dot's error, to the next dot along and to the three below it.
        const val AHEAD = 7.0 / 16
        const val BELOW_BEHIND = 3.0 / 16
        const val BELOW = 5.0 / 16
        const val BELOW_AHEAD = 1.0 / 16
    }
}

/** One dot's share of coverage, 0 to 1, and its colour: the average of the pixels under it, by their alpha. */
private class Dot(val coverage: Double, val rgb: Int)

/** An image's [pixels] as a grid of square dots [dot] pixels across, cut short at its right and bottom edges. */
private class Dots(private val pixels: IntArray, private val width: Int, private val height: Int, private val dot: Int) {
    val columns = (width + dot - 1) / dot
    val rows = (height + dot - 1) / dot

    fun read(column: Int, row: Int): Dot {
        var alpha = 0L
        var r = 0L
        var g = 0L
        var b = 0L
        forEachPixel(column, row) { i ->
            val argb = pixels[i]
            val a = alpha(argb)
            alpha += a
            r += red(argb) * a
            g += green(argb) * a
            b += blue(argb) * a
        }
        val count = minOf(dot, width - column * dot).toLong() * minOf(dot, height - row * dot)
        val rgb = if (alpha == 0L) 0 else argb(0, (r / alpha).toInt(), (g / alpha).toInt(), (b / alpha).toInt())
        return Dot(alpha.toDouble() / (count * OPAQUE), rgb)
    }

    fun write(column: Int, row: Int, argb: Int) {
        val x = column * dot
        val w = minOf(dot, width - x)
        for (y in row * dot until minOf(row * dot + dot, height)) pixels.fill(argb, y * width + x, y * width + x + w)
    }

    private inline fun forEachPixel(column: Int, row: Int, action: (index: Int) -> Unit) {
        val x = column * dot
        val w = minOf(dot, width - x)
        for (y in row * dot until minOf(row * dot + dot, height)) {
            for (i in y * width + x until y * width + x + w) action(i)
        }
    }
}

private const val OPAQUE = 255
private const val CHANNEL = 0xFF
private const val ALPHA_SHIFT = 24
private const val RED_SHIFT = 16
private const val GREEN_SHIFT = 8

private fun alpha(argb: Int) = argb ushr ALPHA_SHIFT

private fun red(argb: Int) = (argb shr RED_SHIFT) and CHANNEL

private fun green(argb: Int) = (argb shr GREEN_SHIFT) and CHANNEL

private fun blue(argb: Int) = argb and CHANNEL

private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl ALPHA_SHIFT) or (r shl RED_SHIFT) or (g shl GREEN_SHIFT) or b
