package com.isycat.cardstudio.core

import java.awt.RenderingHints
import java.awt.image.BufferedImage

/** Resizing card images for print: smooth both ways, without the aliasing a single big downscale step leaves. */
object Scaling {
    /** [image] at [width] × [height], or [image] itself when it's that size already. */
    fun scaled(image: BufferedImage, width: Int, height: Int): BufferedImage {
        var current = image
        // Halve in steps while more than twice too big, so every source pixel counts towards the result.
        while (current.width / 2 >= width && current.height / 2 >= height) {
            current = draw(current, current.width / 2, current.height / 2, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        }
        if (current.width == width && current.height == height) return current
        return draw(current, width, height, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    }

    private fun draw(image: BufferedImage, width: Int, height: Int, interpolation: Any): BufferedImage {
        val out = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val g = out.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.drawImage(image, 0, 0, width, height, null)
        } finally {
            g.dispose()
        }
        return out
    }
}
