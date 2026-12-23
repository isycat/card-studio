package com.isycat.cardstudio.core

import java.awt.image.BufferedImage
import kotlin.math.abs

/**
 * Squares off a card image's rounded corners before its edges are stretched into the gaps, so the fill meets seamlessly
 * where four cards' corners meet instead of leaving notches. A corner is rounded when its own pixel is see-through, or
 * a flat background colour (a scan on white), and the card starts within [MAX_RADIUS] of it along both edges. The
 * corner is then drawn as a square-cut card would have it: the pixels outside the curve, and a band just inside it
 * (where a drawn card has its soft rim and a frame its outline following the curve), carry on the two straight edges
 * beside it, each depth in from an edge as that edge has it past the curve, meeting on the diagonal like a mitred
 * frame. Square corners, and layers that don't reach the card's edges (a foil frame inset from them), are left alone.
 */
object Corners {
    private const val ALPHA_SHIFT = 24
    private const val ALPHA_TOLERANCE = 6
    private const val CARD_SHARE = 0.75
    private const val FRINGE_SHARE = 0.005
    private const val MIN_RUN = 5
    private const val RUN_SHARE = 0.005
    private const val MIN_COLOUR_DISTANCE = 48
    private const val MIN_ROUNDING = 2
    private const val MAX_ASPECT = 2
    private const val DIAGONAL_SHARE = 0.2
    private const val MIN_BAND = 4
    private const val BAND_SHARE = 0.006
    private const val HALF = 0.5
    private const val CHANNEL_MASK = 0xFF
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8

    /** How different two colours look: the sum of their red, green and blue differences. */
    private fun distance(a: Int, b: Int): Int =
        listOf(RED_SHIFT, GREEN_SHIFT, 0).sumOf { shift -> abs((a shr shift and CHANNEL_MASK) - (b shr shift and CHANNEL_MASK)) }

    /** The largest corner radius looked for, as a share of the image's shorter side; real cards are around 5%. */
    const val MAX_RADIUS = 0.1

    /** [image] with its rounded corners filled in, or [image] itself when there's nothing to fill. */
    fun squared(image: BufferedImage): BufferedImage = squareOff(image).image

    /**
     * [image] with its rounded corners squared off ([image] itself when none is), and how far each corner's squaring
     * reaches along its edges, in pixels: 0 for a corner left as it was.
     */
    class Squared(val image: BufferedImage, val topLeft: Int, val topRight: Int, val bottomLeft: Int, val bottomRight: Int)

    /** [image] squared off, saying how far each corner was changed: see [Squared]. */
    fun squareOff(image: BufferedImage): Squared {
        val side = minOf(image.width, image.height)
        if (side < 2) return Squared(image, 0, 0, 0, 0)
        val reach = (side * MAX_RADIUS).toInt().coerceIn(1, side - 1)
        val corners = listOf(false, true).flatMap { bottom -> listOf(false, true).map { right -> Corner(image, right, bottom, reach) } }
        val rounded = corners.filter { it.isRounded }
        if (rounded.isEmpty()) return Squared(image, 0, 0, 0, 0)
        val copy = opaqueCopy(image)
        val (first, second, third, fourth) = corners.map { if (it.isRounded) it.fill(copy) else 0 }
        return Squared(copy, first, second, third, fourth)
    }

    /**
     * One corner of [image], with positions measured from it: i along its row, j along its column. The edges are
     * sampled [reach] from the corner, past any rounding.
     */
    private class Corner(
        private val image: BufferedImage,
        private val right: Boolean,
        private val bottom: Boolean,
        private val reach: Int,
    ) {
        private fun x(i: Int) = if (right) image.width - 1 - i else i

        private fun y(j: Int) = if (bottom) image.height - 1 - j else j

        private fun pixel(i: Int, j: Int) = image.getRGB(x(i), y(j))

        private fun alpha(i: Int, j: Int) = pixel(i, j) ushr ALPHA_SHIFT

        // A layer whose edges are only partly opaque (a translucent foil) counts as solid at the edges' own opacity,
        // and its corners are filled that opaque.
        private val edgeAlpha = minOf(alpha(reach, 0), alpha(0, reach))
        private val solidAlpha = (edgeAlpha - ALPHA_TOLERANCE).coerceAtLeast(1)

        // A scan can round its corners off to a flat background (white paper) instead of see-through pixels: then the
        // corner pixel is that background, and a pixel is the card's once it's well away from it, most of the way to
        // the edge's own colour, so the curve's blended pixels count as background and are painted over too.
        private val background = pixel(0, 0).takeIf { alpha(0, 0) >= solidAlpha }
        private val cardDistance =
            background?.let { bg ->
                (minOf(distance(bg, pixel(reach, 0)), distance(bg, pixel(0, reach))) * CARD_SHARE).toInt()
            } ?: 0

        private fun card(i: Int, j: Int) =
            alpha(i, j) >= solidAlpha && (background == null || distance(pixel(i, j), background) > cardDistance)

        // How far along each edge the card starts; null when it doesn't within reach.
        private val across = (0 until reach).firstOrNull { card(it, 0) }
        private val down = (0 until reach).firstOrNull { card(0, it) }

        val isRounded: Boolean get() = edgeAlpha > 0 && across != null && down != null && !card(0, 0) &&
            (background == null || looksRound())

        // A flat-coloured corner is only taken for a rounded one when it's shaped like one: about as far along both
        // edges, and background a little way in along the diagonal too, so a picture's own corner is left alone.
        private fun looksRound(): Boolean {
            val a = across ?: return false
            val d = down ?: return false
            return cardDistance >= MIN_COLOUR_DISTANCE &&
                a >= MIN_ROUNDING && d >= MIN_ROUNDING && maxOf(a, d) <= minOf(a, d) * MAX_ASPECT &&
                !card((a * DIAGONAL_SHARE).toInt(), (d * DIAGONAL_SHARE).toInt())
        }

        // A scan's curve fades into the paper over a few pixels (more once the scan is enlarged), with JPEG ringing
        // around it, so that fringe is painted over too, or it would show as a pale arc inside the squared corner.
        private val fringe = if (background == null) 0 else 1 + (minOf(image.width, image.height) * FRINGE_SHARE).toInt()

        // How far in from the curve the band painted over reaches: past a soft rim and an outline drawn along it.
        private val band = MIN_BAND + (minOf(image.width, image.height) * BAND_SHARE).toInt()

        /**
         * Paints, into [target], the pixels outside the curve (and its fringe) and in the band just inside it as a
         * square-cut card would have them: each straight edge carried on into the corner at each depth, the two meeting
         * on the diagonal like a mitred frame. Returns how far along the edges it painted.
         */
        fun fill(target: BufferedImage): Int {
            val a = across ?: 0
            val d = down ?: 0
            val extent = (maxOf(a, d) + fringe + 1).coerceAtMost(reach)
            val rowStart = IntArray(extent) { j -> (0 until reach).firstOrNull { card(it, j) } ?: 0 }
            val columnStart = IntArray(extent) { i -> (0 until reach).firstOrNull { card(i, it) } ?: 0 }
            fun outside(i: Int, j: Int) = i < rowStart[j] || j < columnStart[i]

            // Inside the curve but within [band] of it: outside an ellipse [band] smaller, about the curve's centre.
            val rx = (a + fringe).toDouble()
            val ry = (d + fringe).toDouble()
            fun nearCurve(i: Int, j: Int) = nearCurve(i, j, rx, ry)
            // Each edge's colour at each depth, read on its straight part, past the curve.
            val straight = extent
            val top = profile(extent) { depth, along -> pixel(straight + along, depth) }
            val side = profile(extent) { depth, along -> pixel(depth, straight + along) }
            for (j in 0 until extent) {
                for (i in 0 until extent) {
                    if (!nearCurve(i, j) && !outside((i - fringe).coerceAtLeast(0), (j - fringe).coerceAtLeast(0))) continue
                    val colour =
                        when {
                            i < j -> side[i]
                            i > j -> top[j]
                            else -> mix(side[i], top[j])
                        }
                    target.setRGB(x(i), y(j), colour)
                }
            }
            return extent
        }

        /** Whether pixel ([i], [j]) is inside the curve of radii [rx] and [ry] but within [band] of it. */
        private fun nearCurve(i: Int, j: Int, rx: Double, ry: Double): Boolean {
            if (i >= rx || j >= ry) return false
            val innerX = rx - band
            val innerY = ry - band
            if (innerX <= 0 || innerY <= 0) return true
            val dx = (rx - (i + HALF)) / innerX
            val dy = (ry - (j + HALF)) / innerY
            return dx * dx + dy * dy > 1
        }

        /**
         * An edge's colour at each of [depths] depths in from it, read along its straight part ([pixelAt] a depth and a
         * distance along from where that part starts): the median of a short run of pixels, so a scan's noise or a speck
         * on the border doesn't streak the corner, kept close to the corner so it's the border there and not the art
         * further along.
         */
        private fun profile(depths: Int, pixelAt: (depth: Int, along: Int) -> Int): IntArray {
            val run = MIN_RUN + (minOf(image.width, image.height) * RUN_SHARE).toInt()
            return IntArray(depths) { depth -> median(IntArray(run) { pixelAt(depth, it) }) }
        }
    }

    private val ChannelShifts = listOf(ALPHA_SHIFT, RED_SHIFT, GREEN_SHIFT, 0)

    private fun median(pixels: IntArray): Int = ChannelShifts.fold(0) { colour, shift ->
        val values = pixels.map { it ushr shift and CHANNEL_MASK }.sorted()
        colour or (values[values.size / 2] shl shift)
    }

    private fun mix(a: Int, b: Int): Int = ChannelShifts.fold(0) { colour, shift ->
        colour or (((a ushr shift and CHANNEL_MASK) + (b ushr shift and CHANNEL_MASK)) / 2 shl shift)
    }

    private fun opaqueCopy(image: BufferedImage): BufferedImage {
        val copy = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_ARGB)
        val g = copy.createGraphics()
        try {
            g.drawImage(image, 0, 0, null)
        } finally {
            g.dispose()
        }
        return copy
    }
}
