package com.isycat.cardstudio.layered

/**
 * One named layer of a layered picture: [width] x [height] pixels of straight (not premultiplied) RGBA, 8 bits a
 * channel, rows top to bottom, its top left corner at ([x], [y]) on the canvas. It may run past the canvas's edges: the
 * files keep every pixel, as both apps let a layer do.
 */
class PixelLayer(val name: String, val width: Int, val height: Int, val rgba: ByteArray, val x: Int = 0, val y: Int = 0) {
    init {
        require(width > 0 && height > 0) { "A layer needs at least one pixel" }
        require(rgba.size == width * height * CHANNELS) { "$name: ${rgba.size} bytes for $width x $height RGBA pixels" }
    }

    internal val picture get() = Rgba(rgba, width, height)

    /** The smallest box holding every pixel that isn't fully transparent, in the layer's own pixels, or null if none. */
    internal fun opaqueBounds(): Bounds? = picture.let { p -> box(width, height) { px, py -> p.at(px, py, ALPHA) != 0 } }

    internal companion object {
        const val CHANNELS = 4
        const val ALPHA = 3
    }
}

/** A picture: straight RGBA, 8 bits a channel, interleaved, rows top to bottom. */
internal class Rgba(val bytes: ByteArray, val width: Int, val height: Int) {
    /** Channel [c] of pixel ([x], [y]), 0 to 255. */
    fun at(x: Int, y: Int, c: Int): Int = bytes.unsigned((y * width + x) * PixelLayer.CHANNELS + c)
}

/** A box of pixels: [left] and [top] in it, [right] and [bottom] just past it. */
internal data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top

    fun toIntArray() = intArrayOf(left, top, right, bottom)
}

/** The smallest box holding every cell of a [width] x [height] grid that [hit]s, or null when none does. */
internal inline fun box(width: Int, height: Int, hit: (Int, Int) -> Boolean): Bounds? {
    var top = -1
    var bottom = -1
    var left = width
    var right = -1
    for (y in 0 until height) {
        val first = (0 until width).firstOrNull { hit(it, y) } ?: continue
        val last = (width - 1 downTo first).first { hit(it, y) }
        if (top < 0) top = y
        bottom = y
        left = minOf(left, first)
        right = maxOf(right, last)
    }
    return if (top < 0) null else Bounds(left, top, right + 1, bottom + 1)
}
