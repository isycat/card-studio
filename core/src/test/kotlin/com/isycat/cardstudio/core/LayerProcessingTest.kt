package com.isycat.cardstudio.core

import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LayerProcessingTest {
    private fun filled(color: Color, width: Int = 400, height: Int = 400) =
        BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).apply {
            createGraphics().run {
                this.color = color
                fillRect(0, 0, width, height)
                dispose()
            }
        }

    private fun alphas(image: BufferedImage) = image.getRGB(0, 0, image.width, image.height, null, 0, image.width).map { it ushr 24 }

    @Test
    fun `opacity scales alpha and leaves colour`() {
        val out = LayerProcessing.process(filled(Color(10, 20, 30)), Processing(opacity = 0.25))
        assertEquals(Color(10, 20, 30, 64).rgb, out.getRGB(5, 5))
    }

    @Test
    fun `brightness darkens colour and leaves alpha`() {
        val out = LayerProcessing.process(filled(Color(200, 200, 200)), Processing(brightness = 0.5))
        assertEquals(Color(100, 100, 100).rgb, out.getRGB(5, 5))
    }

    @Test
    fun `dithering turns coverage into that share of solid dots`() {
        val out = LayerProcessing.process(filled(Color(255, 255, 255, 77)), Processing(ditherDotMm = 0.1))
        val alphas = alphas(out)
        assertTrue(alphas.all { it == 0 || it == 255 })
        val share = alphas.count { it == 255 }.toDouble() / alphas.size
        assertEquals(0.3, share, 0.02)
        // The dots are white, the colour they were made from.
        assertEquals(Color.WHITE.rgb, out.getRGB(0, 0, out.width, out.height, null, 0, out.width).first { it != 0 })
    }

    /** opacity with dithering should behave as expected. */
    @Test
    fun `opacity thins the dots`() {
        val out = LayerProcessing.process(filled(Color.WHITE), Processing(opacity = 0.4, ditherDotMm = 0.1))
        val share = alphas(out).count { it == 255 }.toDouble() / (out.width * out.height)
        assertEquals(0.4, share, 0.02)
    }

    @Test
    fun `dots are as big as asked, in mm`() {
        val dot = LayerProcessing.dotPx(0.2)
        assertEquals(Units.mmToPxRounded(0.2), dot)
        val out = LayerProcessing.process(filled(Color(255, 255, 255, 128)), Processing(ditherDotMm = 0.2))
        // Each dot's square is all one value.
        for (y in 0 until dot) for (x in 0 until dot) assertEquals(out.getRGB(0, 0) ushr 24, out.getRGB(x, y) ushr 24)
    }

    @Test
    fun `dithering keeps solid parts solid and clear parts clear`() {
        val image = filled(Color.WHITE, 200, 200)
        image.createGraphics().run {
            composite = java.awt.AlphaComposite.Clear
            fillRect(100, 0, 100, 200)
            dispose()
        }
        val out = LayerProcessing.process(image, Processing(ditherDotMm = 0.1))
        assertTrue((0 until 200).all { y -> (0 until 96).all { x -> out.getRGB(x, y) ushr 24 == 255 } })
        assertTrue((0 until 200).all { y -> (100 until 200).all { x -> out.getRGB(x, y) ushr 24 == 0 } })
    }

    @Test
    fun `no processing leaves pixels as they are`() {
        val image = BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB).apply { setRGB(0, 0, Color(1, 2, 3, 4).rgb) }
        LayerProcessing.processInPlace(image, Processing.NONE)
        assertEquals(Color(1, 2, 3, 4).rgb, image.getRGB(0, 0))
    }

    @Test
    fun `white dithers by default and other tags don't`() {
        val settings = LayerSettings()
        assertTrue(settings.applied(LayerTag.WHITE).dither)
        assertEquals(LayerSettings.DEFAULT_DOT_MM, settings.applied(LayerTag.WHITE).processing(LayerTag.WHITE).ditherDotMm)
        assertNull(settings.applied(LayerTag.COLOR).processing(LayerTag.COLOR).ditherDotMm)
        assertNull(settings.copy(dither = false).applied(LayerTag.WHITE).processing(LayerTag.WHITE).ditherDotMm)
        val dotted = settings.copy(dither = true, ditherDotMm = 0.2).applied(LayerTag.COLOR)
        assertEquals(0.2, dotted.processing(LayerTag.COLOR).ditherDotMm)
    }

    @Test
    fun `a depth map is darkened against the tallest on its sheet`() {
        val low = LayerSettings(depthMm = 0.15).applied(LayerTag.DEPTH)
        assertEquals(0.5, low.processing(LayerTag.DEPTH, tallestDepthMm = 0.3).brightness, 1e-9)
        assertEquals(1.0, low.processing(LayerTag.COLOR, tallestDepthMm = 0.3).brightness)
    }

    @Test
    fun `a layer's own settings win over its tag's and the rest follow the tag's or the defaults`() {
        val project = LayerSettings(opacity = 0.5, dither = false, depthMm = 0.6)
        val card = LayerSettings(opacity = 0.8)
        val applied = (card over project).applied(LayerTag.WHITE)
        assertEquals(AppliedSettings(opacity = 0.8, dither = false, ditherDotMm = LayerSettings.DEFAULT_DOT_MM, depthMm = 0.6), applied)
        assertEquals(project, LayerSettings.NONE over project)
        assertNull(LayerSettings().orNull())
        assertEquals(card, card.orNull())
    }
}
