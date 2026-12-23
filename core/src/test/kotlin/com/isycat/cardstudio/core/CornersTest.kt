package com.isycat.cardstudio.core

import java.awt.BasicStroke
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CornersTest {
    private fun image(draw: java.awt.Graphics2D.() -> Unit) = BufferedImage(100, 140, BufferedImage.TYPE_INT_ARGB).apply {
        createGraphics().apply {
            draw()
            dispose()
        }
    }

    @Test
    fun `rounded corners are filled with the colour at the curve`() {
        val red = Color(200, 30, 30).rgb
        val card =
            image {
                color = Color(red)
                fillRoundRect(0, 0, 100, 140, 16, 16)
            }
        val squared = Corners.squared(card)
        listOf(0 to 0, 99 to 0, 0 to 139, 99 to 139).forEach { (x, y) ->
            assertEquals(0, card.getRGB(x, y) ushr 24, "the original corner at $x,$y is see-through")
            assertEquals(red, squared.getRGB(x, y), "the squared corner at $x,$y is filled")
        }
        assertEquals(red, squared.getRGB(50, 70))
        assertEquals(0, card.getRGB(0, 0) ushr 24, "the original image is left as it was")
    }

    @Test
    fun `a translucent layer's corners are filled as translucent as its edges`() {
        val glaze = Color(240, 200, 60, 128)
        val foil =
            image {
                color = glaze
                fillRoundRect(0, 0, 100, 140, 16, 16)
            }
        assertEquals(foil.getRGB(50, 0), Corners.squared(foil).getRGB(0, 0))
    }

    @Test
    fun `corners rounded off to white paper are filled too`() {
        val border = Color(40, 40, 46).rgb
        val scan =
            image {
                color = Color.WHITE
                fillRect(0, 0, 100, 140)
                color = Color(border)
                fillRoundRect(0, 0, 100, 140, 16, 16)
            }
        val squared = Corners.squared(scan)
        listOf(0 to 0, 99 to 0, 0 to 139, 99 to 139).forEach { (x, y) ->
            assertEquals(Color.WHITE.rgb, scan.getRGB(x, y))
            assertEquals(border, squared.getRGB(x, y), "the white corner at $x,$y is filled")
        }
    }

    @Test
    fun `a noisy scan's corners are filled in the border's colour, without its pale fringe`() {
        val border = Color(78, 78, 82)
        val scan = grainy(
            BufferedImage(300, 420, BufferedImage.TYPE_INT_ARGB).apply {
                createGraphics().apply {
                    setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                    color = Color.WHITE
                    fillRect(0, 0, 300, 420)
                    color = border
                    fillRoundRect(0, 0, 300, 420, 40, 40)
                    dispose()
                }
            },
        )
        val squared = Corners.squared(scan)
        val corners = (0 until 12).flatMap { i ->
            (0 until 12).flatMap { j -> listOf(i to j, 299 - i to j, i to 419 - j, 299 - i to 419 - j) }
        }
        corners.forEach { (x, y) ->
            val c = Color(squared.getRGB(x, y))
            val off = abs(c.red - border.red) + abs(c.green - border.green) + abs(c.blue - border.blue)
            assertTrue(off <= 24, "the corner pixel at $x,$y is $c, not the border's colour")
        }
    }

    /** [image] with JPEG-like grain on its dark pixels, so no one pixel along the border is quite the border's colour. */
    private fun grainy(image: BufferedImage): BufferedImage {
        val noise = Random(7)
        fun grain(v: Int) = (v + noise.nextInt(-6, 7)).coerceIn(0, 255)
        (0 until image.height).flatMap { y -> (0 until image.width).map { x -> x to y } }.forEach { (x, y) ->
            val c = Color(image.getRGB(x, y))
            if (c.red < 128) image.setRGB(x, y, Color(grain(c.red), grain(c.green), grain(c.blue)).rgb)
        }
        return image
    }

    @Test
    fun `a picture whose corner is just a different colour is left alone`() {
        val art =
            image {
                color = Color(30, 90, 160)
                fillRect(0, 0, 100, 140)
                color = Color.WHITE
                fillRect(0, 0, 30, 6)
            }
        assertSame(art, Corners.squared(art))
    }

    @Test
    fun `square cards and layers that don't reach the edges are left alone`() {
        val square = image { fillRect(0, 0, 100, 140) }
        assertSame(square, Corners.squared(square))

        val frame =
            image {
                color = Color.ORANGE
                stroke = BasicStroke(3f)
                drawRoundRect(4, 4, 92, 132, 16, 16)
            }
        assertSame(frame, Corners.squared(frame))
    }
}
