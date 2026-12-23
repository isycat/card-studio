package com.isycat.cardstudio.core

import java.awt.BasicStroke
import java.awt.Color
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * "fill gaps is creating these awful artifacts on the sides and corners" (a pale band along a
 * card's edge, a dark one along the next card's, and rounded arcs where four cards meet). A card drawn to whole pixels
 * has a soft, partly see-through rim, and a frame can have a thin outline; the fill stretched those.
 */
class EdgeFillTest {
    /**
     * A card as a generator draws one: a silver border shading from left to right, with rounded corners, a soft rim
     * (the card's edge falls between pixels), a 2 px dark outline just inside it, and a picture in the middle.
     */
    private fun drawnCard(width: Int = 400, height: Int = 560) = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).apply {
        createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
            val shape = RoundRectangle2D.Double(RIM, RIM, width - 2 * RIM, height - 2 * RIM, 40.0, 40.0)
            paint = GradientPaint(0f, 0f, LIGHT_SILVER, width.toFloat(), 0f, DARK_SILVER)
            fill(shape)
            // The outline, just inside the edge.
            color = OUTLINE
            stroke = BasicStroke(2f)
            draw(RoundRectangle2D.Double(RIM + 1, RIM + 1, width - 2 * RIM - 2, height - 2 * RIM - 2, 38.0, 38.0))
            color = PICTURE
            fillRect(30, 30, width - 60, height - 60)
            dispose()
        }
    }

    private fun Int.alpha() = this ushr 24

    private fun Int.channels() = listOf(this shr 16 and 0xFF, this shr 8 and 0xFF, this and 0xFF)

    private fun near(expected: Color, actual: Int, tolerance: Int = 3) =
        actual.alpha() == 255 && expected.rgb.channels().zip(actual.channels()).all { (e, a) -> abs(e - a) <= tolerance }

    // The border's own colour at x on the card above: its shading, at that point.
    private fun borderAt(x: Int, width: Int): Color {
        val t = x.toDouble() / width
        fun mix(a: Int, b: Int) = (a + (b - a) * t).toInt()
        return Color(
            mix(LIGHT_SILVER.red, DARK_SILVER.red),
            mix(LIGHT_SILVER.green, DARK_SILVER.green),
            mix(LIGHT_SILVER.blue, DARK_SILVER.blue),
        )
    }

    @Test
    fun `the soft rim is painted over in the border's colour, and the edges stretch with it`() {
        val card = drawnCard()
        assertTrue(card.getRGB(200, 0).alpha() in 1..254, "the card as drawn has a soft rim")
        val source = EdgeFill.prepare(card)
        for (x in listOf(40, 120, 200, 280, 360)) {
            val border = borderAt(x, card.width)
            assertTrue(
                near(border, source.top[x], 6),
                "the top edge at $x stretches the border $border, not its rim or outline: ${Integer.toHexString(
                    source.top[x],
                )}; column ${(0..12).map {
                    Integer.toHexString(card.getRGB(x, it))
                }}",
            )
            assertTrue(near(border, source.bottom[x], 6), "so does the bottom edge at $x")
            assertEquals(source.top[x], source.image.getRGB(x, 0), "the card meets its fill without a seam at $x")
        }
        for (y in listOf(40, 280, 520)) {
            assertTrue(near(borderAt(0, card.width), source.left[y], 6), "the left edge at $y")
            assertTrue(near(borderAt(card.width - 1, card.width), source.right[y], 6), "the right edge at $y")
        }
        assertEquals(card.getRGB(200, 280), source.image.getRGB(200, 280), "the card inside its rim is left as it was")
        assertEquals(card.getRGB(200, 6), source.image.getRGB(200, 6), "and so is the outline")
    }

    @Test
    fun `where four cards meet, the gaps hold only the cards' border colours`() {
        val card = drawnCard()
        // Four cards 1 mm (44 px) apart, two by two, on a page just big enough, filled.
        val layout = LayoutEngine.layout(4, CardSize(card.width, card.height), PageFrame.custom(21.0, 28.0), Spacing.gap(1.0))
        assertEquals(4, layout.perPage, "two by two")
        val sheet = LayerExporter.render(layout, List(4) { listOf(Print(card)) }, 0, fill = Fill(0.0))
        val areas = layout.areas(List(4) { SheetCard(CardSize(card.width, card.height)) }, 0, Fill(0.0))
        val (topLeft, topRight, bottomLeft) = Triple(areas[0], areas[1], areas[2])
        // Every pixel of the gaps, and of the square where they cross, is a border colour from one of the cards.
        val allowed = (0 until card.width).flatMap { x -> listOf(borderAt(x, card.width)) }
        fun isBorder(pixel: Int) = allowed.any { near(it, pixel, 7) }
        val bad = mutableListOf<String>()
        for (y in topLeft.top until bottomLeft.bottom) {
            for (x in topLeft.right until topRight.left) {
                if (!isBorder(sheet.getRGB(x, y))) {
                    bad +=
                        "$x,$y=${Integer.toHexString(sheet.getRGB(x, y))}"
                }
            }
        }
        for (x in topLeft.left until topRight.right) {
            for (y in topLeft.bottom until bottomLeft.top) {
                if (!isBorder(sheet.getRGB(x, y))) {
                    bad +=
                        "$x,$y=${Integer.toHexString(sheet.getRGB(x, y))}"
                }
            }
        }
        assertTrue(bad.isEmpty(), "${bad.size} gap pixels aren't a border colour, first ${bad.take(5)}: ${areas.take(3)}")
        // No arc where the rounded corner was: past the outline, the squared corner is the border, as along the edges.
        for (d in 4 until 16) {
            val pixel = sheet.getRGB(topLeft.right - 1 - d, topLeft.bottom - 1 - d)
            assertTrue(isBorder(pixel), "the corner $d in on the diagonal is ${Integer.toHexString(pixel)}")
        }
    }

    @Test
    fun `a layer that doesn't reach the edges gets no fill and keeps its pixels`() {
        val inset = BufferedImage(200, 280, BufferedImage.TYPE_INT_ARGB).apply {
            createGraphics().apply {
                color = PICTURE
                fillRect(20, 20, 160, 240)
                dispose()
            }
        }
        val source = EdgeFill.prepare(inset)
        assertTrue(source.top.all { it == 0 } && source.left.all { it == 0 }, "nothing to stretch")
        for (y in 0 until 280) for (x in 0 until 200) assertEquals(inset.getRGB(x, y), source.image.getRGB(x, y))
    }

    @Test
    fun `a translucent layer is filled as translucent as it is`() {
        val glaze = Color(240, 200, 60, 128)
        val foil = BufferedImage(200, 280, BufferedImage.TYPE_INT_ARGB).apply {
            createGraphics().apply {
                setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                color = glaze
                fill(RoundRectangle2D.Double(RIM, RIM, 200 - 2 * RIM, 280 - 2 * RIM, 20.0, 20.0))
                dispose()
            }
        }
        val source = EdgeFill.prepare(foil)
        assertEquals(foil.getRGB(100, 140), source.top[100])
        assertEquals(foil.getRGB(100, 140), source.image.getRGB(100, 0))
    }

    @Test
    fun `an opaque card with crisp edges is drawn as it was`() {
        val crisp = BufferedImage(200, 280, BufferedImage.TYPE_INT_ARGB).apply {
            createGraphics().apply {
                paint = GradientPaint(0f, 0f, LIGHT_SILVER, 200f, 280f, DARK_SILVER)
                fillRect(0, 0, 200, 280)
                dispose()
            }
        }
        val source = EdgeFill.prepare(crisp)
        for (y in 0 until 280) for (x in 0 until 200) assertEquals(crisp.getRGB(x, y), source.image.getRGB(x, y))
    }

    private companion object {
        const val RIM = 0.4
        val LIGHT_SILVER = Color(200, 200, 205)
        val DARK_SILVER = Color(150, 150, 160)
        val OUTLINE = Color(40, 40, 40)
        val PICTURE = Color(90, 40, 150)
    }
}
