package com.isycat.cardstudio.core

import java.awt.image.BufferedImage

/**
 * A card image made ready for filling the gaps around it: [image] is the card with its rounded corners squared off
 * ([Corners]) and its soft outer pixels (the anti-aliased, partly see-through rim a drawn or scaled card has) painted
 * over, and [top], [bottom], [left] and [right] are the colours each edge is stretched out with, one per pixel along it
 * (left to right, top to bottom). An edge colour is 0, see-through, where the image doesn't reach that edge.
 */
class FillSource(val image: BufferedImage, val top: IntArray, val bottom: IntArray, val left: IntArray, val right: IntArray) {
    /** The four edges' colours as images one pixel deep: [top] and [bottom] [image] wide, [left] and [right] as tall. */
    val strips: EdgeStrips by lazy {
        fun row(colours: IntArray) =
            BufferedImage(colours.size, 1, BufferedImage.TYPE_INT_ARGB).apply { setRGB(0, 0, colours.size, 1, colours, 0, colours.size) }
        fun column(colours: IntArray) =
            BufferedImage(1, colours.size, BufferedImage.TYPE_INT_ARGB).apply { setRGB(0, 0, 1, colours.size, colours, 0, 1) }
        EdgeStrips(row(top), row(bottom), column(left), column(right))
    }

    /**
     * The colour the gap beyond a corner is filled with, [across] out sideways and [down] out up or down from it (in
     * any one unit): the two edges' colours at that corner, meeting on the diagonal like a mitred frame.
     */
    fun corner(right: Boolean, bottom: Boolean, across: Int, down: Int): Int {
        val horizontal = if (bottom) this.bottom else top
        val vertical = if (right) this.right else left
        val along = if (right) horizontal.lastIndex else 0
        val alongSide = if (bottom) vertical.lastIndex else 0
        return if (down >= across) horizontal[along] else vertical[alongSide]
    }
}

/** A [FillSource]'s edge colours as one-pixel-deep images, to draw stretched. */
class EdgeStrips(val top: BufferedImage, val bottom: BufferedImage, val left: BufferedImage, val right: BufferedImage)

/**
 * Prepares card images for filling the gaps ([FillSource]). A card's outermost row of pixels is a poor colour to
 * stretch: a card drawn or scaled to whole pixels has a soft rim there, partly see-through, which prints paler (or
 * darker) than the border beside it, and a scan or a frame may have a thin line or fringe of another colour. So each
 * edge's colour is read a little way in: at each pixel along the edge, the median of a short run of pixels going in,
 * from the first that's as solid as the card is there. The soft rim in front of that is painted in the same colour, so
 * the card meets its fill without a seam. A layer that doesn't reach an edge (art or a foil frame inset from it) gets no
 * fill there and keeps its pixels.
 */
object EdgeFill {
    private const val ALPHA_SHIFT = 24
    private const val CHANNEL_MASK = 0xFF
    private const val ALPHA_TOLERANCE = 6

    /** How deep a soft rim can be, as a share of the shorter side (about 7 px on a full-size card), and at least [MIN_RIM]. */
    private const val RIM_SHARE = 0.0025
    private const val MIN_RIM = 2

    /**
     * How deep the run of pixels an edge's colour is read from is, as a share of the shorter side (about 17 px on a
     * full-size card), and at least [MIN_RUN]: its median outvotes an outline or fringe up to half as deep.
     */
    private const val RUN_SHARE = 0.006
    private const val MIN_RUN = 7

    private val CHANNEL_SHIFTS = intArrayOf(ALPHA_SHIFT, 16, 8, 0)

    /** [image] made ready for filling: see [FillSource]. */
    fun prepare(image: BufferedImage): FillSource {
        val squared = Corners.squareOff(image)
        val out = if (squared.image === image) copy(image) else squared.image
        val side = minOf(out.width, out.height)
        val rim = maxOf(MIN_RIM, (side * RIM_SHARE).toInt()).coerceAtMost(side / 2)
        val run = maxOf(MIN_RUN, (side * RUN_SHARE).toInt()).coerceAtMost(side / 2)
        val w = out.width
        val h = out.height
        // Each edge: how many pixels along it, and the pixel at a position along it and a depth in from it.
        val top = edge(out, w, rim, run) { along, depth -> along to depth }
        val bottom = edge(out, w, rim, run) { along, depth -> along to h - 1 - depth }
        val left = edge(out, h, rim, run) { along, depth -> depth to along }
        val right = edge(out, h, rim, run) { along, depth -> w - 1 - depth to along }
        // Along a squared corner, an edge is the corner carried on from the straight edges, and its pixels at each
        // depth are the other edge's lines (an outline, say) running across: it's stretched in its straight part's
        // colour, so the gap beyond the corner is the border, not those lines drawn out.
        top.evenOut(squared.topLeft, squared.topRight)
        bottom.evenOut(squared.bottomLeft, squared.bottomRight)
        left.evenOut(squared.topLeft, squared.bottomLeft)
        right.evenOut(squared.topRight, squared.bottomRight)
        return FillSource(out, top, bottom, left, right)
    }

    /**
     * Reads one edge of [image] ([length] pixels along it, [at] giving the x, y of a position and depth) and paints its
     * soft rim, returning its colours.
     */
    private inline fun edge(
        image: BufferedImage,
        length: Int,
        rim: Int,
        run: Int,
        at: (along: Int, depth: Int) -> Pair<Int, Int>,
    ): IntArray {
        val reach = rim + run
        val column = IntArray(reach)
        val colours = IntArray(length)
        val pixels = IntArray(run)
        for (along in 0 until length) {
            for (depth in 0 until reach) {
                val (x, y) = at(along, depth)
                column[depth] = image.getRGB(x, y)
            }
            // As solid as the card is here: a translucent layer counts as solid at its own opacity.
            val solid = (column.maxOf { it ushr ALPHA_SHIFT } - ALPHA_TOLERANCE).coerceAtLeast(1)
            val start = (0 until rim).firstOrNull { (column[it] ushr ALPHA_SHIFT) >= solid } ?: continue
            for (i in 0 until run) pixels[i] = column[start + i]
            val colour = median(pixels)
            colours[along] = colour
            for (depth in 0 until start) {
                val (x, y) = at(along, depth)
                image.setRGB(x, y, colour)
            }
        }
        return colours
    }

    /** Gives the first [start] colours the one after them, and the last [end] the one before them. */
    private fun IntArray.evenOut(start: Int, end: Int) {
        if (start in 1 until size) fill(this[start], 0, start)
        if (end in 1 until size) fill(this[lastIndex - end], size - end, size)
    }

    private fun median(pixels: IntArray): Int {
        val values = IntArray(pixels.size)
        var colour = 0
        for (shift in CHANNEL_SHIFTS) {
            for (i in pixels.indices) values[i] = pixels[i] ushr shift and CHANNEL_MASK
            values.sort()
            colour = colour or (values[values.size / 2] shl shift)
        }
        return colour
    }

    private fun copy(image: BufferedImage): BufferedImage {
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
