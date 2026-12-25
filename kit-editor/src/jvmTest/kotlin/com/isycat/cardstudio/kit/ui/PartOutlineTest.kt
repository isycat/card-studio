package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.boundingRect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.isycat.cardstudio.kit.dev.useComposeGraphics
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PartOutlineTest {
    @BeforeTest
    fun graphics() = useComposeGraphics()

    // A card 300 x 420 on a 400 x 520 preview, 50 pixels in from its edges.
    private val view = PreviewView().apply {
        size = IntSize(PREVIEW_W, PREVIEW_H)
        card = Size(CARD_W, CARD_H)
        marginPx = MARGIN
    }
    private val card = view.cardShape(view.card, CORNER_SHARE)

    // Which pixels [rect]'s outline paints, on a clear preview.
    private fun outline(rect: Rect, dashed: Boolean, card: RoundRect? = this.card): List<Offset> {
        val image = ImageBitmap(PREVIEW_W, PREVIEW_H)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(PREVIEW_W.toFloat(), PREVIEW_H.toFloat())) {
            drawPartOutline(rect, Color.Red, dashed, card)
        }
        val pixels = image.toPixelMap()
        return (0 until PREVIEW_H).flatMap { y ->
            (0 until PREVIEW_W).filter { x -> pixels[x, y].alpha > 0f }.map { x -> Offset(x + 0.5f, y + 0.5f) }
        }
    }

    // The box round [pixels].
    private fun extent(pixels: List<Offset>) =
        Rect(pixels.minOf { it.x }, pixels.minOf { it.y }, pixels.maxOf { it.x }, pixels.maxOf { it.y })

    // Whether [point] is on the card, its rounded corners cut off.
    private fun onCard(point: Offset): Boolean {
        val box = card.boundingRect
        if (!box.contains(point)) return false
        val r = card.topLeftCornerRadius.x
        val cx = point.x.coerceIn(box.left + r, box.right - r)
        val cy = point.y.coerceIn(box.top + r, box.bottom - r)
        return (point - Offset(cx, cy)).getDistance() <= r + EDGE
    }

    @Test
    fun `the card's shape is where the preview draws the card`() {
        assertEquals(view.toScreen(Rect(Offset.Zero, view.card)), card.boundingRect)
        assertEquals(card.boundingRect.width * CORNER_SHARE, card.topLeftCornerRadius.x, 0.001f)
    }

    @Test
    fun `a part that fills the card is outlined just inside its edges and corners, never past them`() {
        for (dashed in listOf(true, false)) {
            val drawn = outline(Rect(Offset.Zero, view.card).let(view::toScreen), dashed)
            assertTrue(drawn.isNotEmpty())
            assertTrue(drawn.all(::onCard), "${drawn.filterNot(::onCard).take(5)}")
            // Along each straight edge, right on it.
            val box = card.boundingRect
            val r = card.topLeftCornerRadius.x
            assertTrue(drawn.any { it.y < box.top + 2 * EDGE && it.x in box.left + r..box.right - r }, "top edge")
            assertTrue(drawn.any { it.y > box.bottom - 2 * EDGE && it.x in box.left + r..box.right - r }, "bottom edge")
            assertTrue(drawn.any { it.x < box.left + 2 * EDGE && it.y in box.top + r..box.bottom - r }, "left edge")
            assertTrue(drawn.any { it.x > box.right - 2 * EDGE && it.y in box.top + r..box.bottom - r }, "right edge")
        }
    }

    @Test
    fun `a part running off the card is outlined where it's on the card`() {
        val box = card.boundingRect
        val past = Rect(box.right - 40f, box.top + 100f, box.right + 60f, box.top + 140f)
        val drawn = outline(past, dashed = false)
        assertTrue(drawn.isNotEmpty())
        assertTrue(drawn.all(::onCard), "${drawn.filterNot(::onCard).take(5)}")
        assertTrue(drawn.any { it.x > box.right - 2 * EDGE }, "it closes along the card's edge")
    }

    @Test
    fun `a part well inside the card is outlined round it, as without the card`() {
        val inside = Rect(120f, 200f, 220f, 240f)
        for (dashed in listOf(true, false)) {
            assertEquals(extent(outline(inside, dashed, card = null)), extent(outline(inside, dashed)))
        }
    }

    private companion object {
        const val PREVIEW_W = 400
        const val PREVIEW_H = 520
        const val CARD_W = 300f
        const val CARD_H = 420f
        const val MARGIN = 50f
        const val CORNER_SHARE = 0.045f

        // A pixel's worth of antialiasing at an edge.
        const val EDGE = 1.5f
    }
}
