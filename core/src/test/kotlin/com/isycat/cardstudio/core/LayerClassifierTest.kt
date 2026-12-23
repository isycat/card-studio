package com.isycat.cardstudio.core

import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals

class LayerClassifierTest {
    private fun image(fill: (x: Int, y: Int) -> Color?): BufferedImage {
        val image = BufferedImage(200, 280, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                fill(x, y)?.let { image.setRGB(x, y, it.rgb) }
            }
        }
        return image
    }

    private fun hue(x: Int, y: Int) = Color.getHSBColor((x + y) / 480f, 0.8f, 0.9f)

    @Test
    fun `opaque coloured art is the colour layer`() {
        assertEquals(LayerTag.COLOR, LayerClassifier.classify(image(::hue)))
    }

    @Test
    fun `coloured art with lots of transparency is an overlay`() {
        assertEquals(LayerTag.OVERLAY, LayerClassifier.classify(image { x, y -> if (y < 60) hue(x, y) else null }))
    }

    @Test
    fun `white on transparent is a white ink mask`() {
        assertEquals(LayerTag.WHITE, LayerClassifier.classify(image { x, _ -> if (x < 80) Color.WHITE else null }))
    }

    @Test
    fun `opaque greyscale is a depth map`() {
        assertEquals(LayerTag.DEPTH, LayerClassifier.classify(image { x, _ -> Color(x, x, x) }))
    }

    @Test
    fun `a fully transparent image is an empty overlay`() {
        assertEquals(LayerTag.OVERLAY, LayerClassifier.classify(image { _, _ -> null }))
    }

    @Test
    fun `mostly opaque art with a transparent border stays colour`() {
        assertEquals(LayerTag.COLOR, LayerClassifier.classify(image { x, y -> if (x < 10) null else hue(x, y) }))
    }
}
