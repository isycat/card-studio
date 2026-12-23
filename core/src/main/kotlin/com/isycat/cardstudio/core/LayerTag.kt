package com.isycat.cardstudio.core

import java.awt.image.BufferedImage
import java.util.Locale

/**
 * Names a printed layer. A tag is what makes a layer: every card's image with the same tag lands on that tag's sheet
 * when exported, whatever order the card lists its images in. The built-in tags are detected from the image; anything
 * else is a custom tag the user made.
 */
data class LayerTag(val name: String) {
    /** File name stem for this tag's exported sheet, e.g. `gold-foil` for "Gold foil". */
    val fileName: String
        get() = name.lowercase(Locale.ROOT).replace(NON_WORD, "-").trim('-').ifEmpty { "layer" }

    val isBuiltIn: Boolean get() = this in BUILT_IN

    /** White masks and depth maps would hide the artwork under them, so previews leave them out until asked. */
    val isMask: Boolean get() = this == WHITE || this == DEPTH

    /** Tags are unique regardless of case, so "foil" and "Foil" are the same tag. */
    fun sameAs(other: String): Boolean = name.trim().equals(other.trim(), ignoreCase = true)

    companion object {
        /** Opaque, coloured artwork: the base print. */
        val COLOR = LayerTag("Color")

        /** Coloured with a lot of transparency (a frame, text, foil art): printed on top of the colour layer. */
        val OVERLAY = LayerTag("Overlay")

        /** Only white where it isn't transparent: a white ink / underbase mask. */
        val WHITE = LayerTag("White")

        /** Opaque greyscale: a depth, height or texture map. */
        val DEPTH = LayerTag("Depth")

        /**
         * In their default stacking order, bottom first: the white underbase, the colour on it, overlays over that and
         * the depth map on top. A new image is placed after the images whose tags come before its own.
         */
        val BUILT_IN = listOf(WHITE, COLOR, OVERLAY, DEPTH)

        /** The default stacking order with [custom] tags: those print over the built-in inks, under the depth map. */
        fun defaultOrder(custom: List<LayerTag>): List<LayerTag> = BUILT_IN - DEPTH + custom + DEPTH

        private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    }
}

/** Guesses which built-in [LayerTag] an image is from a sample of its pixels. */
object LayerClassifier {
    // Roughly this many pixels are sampled, so a 4000px card classifies as fast as a thumbnail.
    private const val SAMPLE_TARGET = 40_000
    private const val TRANSPARENT_ALPHA = 16
    private const val OPAQUE_ALPHA = 128

    // A pixel is grey when its channels are this close, and white when every channel is above WHITE_MIN.
    private const val GREY_SPREAD = 12
    private const val WHITE_MIN = 230

    /** At least this share of transparent pixels makes a layer an overlay (or a white mask). */
    const val OVERLAY_TRANSPARENCY = 0.2

    /** At least this share of the opaque pixels must be grey (depth) or white (white mask). */
    const val GREY_SHARE = 0.95
    const val WHITE_SHARE = 0.98

    data class Stats(val transparentShare: Double, val greyShare: Double, val whiteShare: Double, val opaqueSamples: Int)

    fun classify(image: BufferedImage): LayerTag = classify(stats(image))

    fun classify(stats: Stats): LayerTag = when {
        // Nothing opaque at all reads as an empty overlay: it can only add to what's under it.
        stats.opaqueSamples == 0 -> LayerTag.OVERLAY
        stats.transparentShare >= OVERLAY_TRANSPARENCY && stats.whiteShare >= WHITE_SHARE -> LayerTag.WHITE
        stats.transparentShare >= OVERLAY_TRANSPARENCY -> LayerTag.OVERLAY
        stats.greyShare >= GREY_SHARE -> LayerTag.DEPTH
        else -> LayerTag.COLOR
    }

    fun stats(image: BufferedImage): Stats {
        val step = maxOf(1, kotlin.math.sqrt(image.width.toDouble() * image.height / SAMPLE_TARGET).toInt())
        var samples = 0
        var transparent = 0
        var opaque = 0
        var grey = 0
        var white = 0
        for (y in 0 until image.height step step) {
            for (x in 0 until image.width step step) {
                val argb = image.getRGB(x, y)
                val a = argb ushr 24
                val r = (argb shr 16) and 0xFF
                val g = (argb shr 8) and 0xFF
                val b = argb and 0xFF
                samples++
                if (a < TRANSPARENT_ALPHA) transparent++
                if (a < OPAQUE_ALPHA) continue
                opaque++
                if (maxOf(r, g, b) - minOf(r, g, b) < GREY_SPREAD) grey++
                if (minOf(r, g, b) > WHITE_MIN) white++
            }
        }
        return Stats(
            transparentShare = transparent.toDouble() / samples,
            greyShare = if (opaque == 0) 0.0 else grey.toDouble() / opaque,
            whiteShare = if (opaque == 0) 0.0 else white.toDouble() / opaque,
            opaqueSamples = opaque,
        )
    }
}
