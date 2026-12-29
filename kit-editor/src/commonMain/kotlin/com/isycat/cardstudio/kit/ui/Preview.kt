package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.boundingRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.concurrent.Volatile
import kotlin.math.roundToInt

/** The shadow of a card of [shape], where the card does not cover it. */
internal fun DrawScope.drawCardShadow(shape: RoundRect) {
    val bounds = shape.boundingRect
    val corner = shape.topLeftCornerRadius
    clipRect(top = bounds.bottom - corner.y) {
        translate(0f, SHADOW_DROP) { drawRoundRect(Color.Black.copy(alpha = SHADOW_ALPHA), bounds.topLeft, bounds.size, corner) }
    }
}

/** A line round the outside of the card, so that a black border shows on a dark background. It covers none of the card. */
internal fun DrawScope.drawCardEdge(shape: RoundRect, color: Color) {
    val width = 1.dp.toPx()
    val bounds = shape.boundingRect.inflate(width / 2)
    val corner = shape.topLeftCornerRadius.let { CornerRadius(it.x + width / 2, it.y + width / 2) }
    drawRoundRect(color.copy(alpha = EDGE_ALPHA), bounds.topLeft, bounds.size, corner, Stroke(width))
}

/** What is under a card of [shape]: the see-through checkerboard, or [under], when one layer is shown. */
internal fun DrawScope.drawCardGround(shape: RoundRect, under: Color?) {
    val bounds = shape.boundingRect
    val corner = shape.topLeftCornerRadius
    if (under != null) drawRoundRect(under, bounds.topLeft, bounds.size, corner) else drawSeeThrough(bounds, corner)
}

/** The shape of a card of [size], its corners rounded by [cornerShare] of its width. */
internal fun cardShape(size: Rect, cornerShare: Float) = RoundRect(size, CornerRadius(size.width * cornerShare))

/** Draws with [draw] in card pixels, where [view] shows the card. */
internal fun DrawScope.onCard(view: PreviewView, draw: DrawScope.() -> Unit) = withTransform({
    translate(view.origin.x, view.origin.y)
    scale(view.scale, view.scale, Offset.Zero)
}, draw)

/**
 * The card's shape on the preview at [view]'s zoom: its box on screen, its corners rounded by [cornerShare] of its width
 * ([cardSize] is in card pixels). It's where the preview draws the card, and what keeps outlines on it.
 */
fun PreviewView.cardShape(cardSize: Size, cornerShare: Float): RoundRect = cardShape(toScreen(Rect(Offset.Zero, cardSize)), cornerShare)

/**
 * The outline round a part of the card on the preview, just outside [rect]: solid for the picked one, [dashed] for the
 * one pointed at. It's drawn in [color] over a thin dark edge, so it shows on a light frame (a silver strip, a pale
 * name bar) as well as on a dark one. Given the [card]'s shape ([cardShape]), it stays on the card: a part that reaches
 * the card's edge is outlined just inside it instead, its corners rounded as the card's are where it meets them, and
 * nothing of it is drawn past the card. A ring is outlined along the edge of its [hole] too, except where that is the
 * card's edge.
 */
fun DrawScope.drawPartOutline(rect: Rect, color: Color, dashed: Boolean, card: RoundRect? = null, hole: Rect? = null) {
    val width = if (dashed) HOVER_STROKE else PICKED_STROKE
    val line = Stroke(width, pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(DASH, DASH)) else null)
    val edge = Stroke(width + 2 * OUTLINE_EDGE)
    val around = rect.inflate(OUTLINE_PAD)
    val shape =
        if (card == null) {
            RoundRect(around, CornerRadius(OUTLINE_CORNER))
        } else {
            val inside = card.boundingRect.deflate(edge.width / 2)
            val box = around.intersect(inside)
            if (box.width <= 0f || box.height <= 0f) return
            onCard(box, inside, card, edge.width / 2)
        }
    val outline = Path().apply { addRoundRect(shape) }
    if (hole != null) {
        val inner = Path().apply { addRoundRect(RoundRect(hole, CornerRadius(OUTLINE_CORNER))) }
        outline.op(outline, inner, PathOperation.Difference)
    }
    val draw: DrawScope.() -> Unit = {
        drawPath(outline, OUTLINE_UNDER, style = edge)
        drawPath(outline, color, style = line)
    }
    if (card == null) draw() else clipPath(Path().apply { addRoundRect(card) }, block = draw)
}

// [box] (kept [inside] the card) with the outline's own corners, except where it meets the card's edges at one of the
// card's corners: there it rounds as the card does, [inset] in from it, so it runs along the card's edge.
private fun onCard(box: Rect, inside: Rect, card: RoundRect, inset: Float): RoundRect {
    val left = box.left <= inside.left
    val top = box.top <= inside.top
    val right = box.right >= inside.right
    val bottom = box.bottom >= inside.bottom
    fun corner(meets: Boolean, of: CornerRadius) =
        if (meets) CornerRadius(maxOf(OUTLINE_CORNER, of.x - inset), maxOf(OUTLINE_CORNER, of.y - inset)) else CornerRadius(OUTLINE_CORNER)
    return RoundRect(
        box,
        topLeft = corner(left && top, card.topLeftCornerRadius),
        topRight = corner(right && top, card.topRightCornerRadius),
        bottomRight = corner(right && bottom, card.bottomRightCornerRadius),
        bottomLeft = corner(left && bottom, card.bottomLeftCornerRadius),
    )
}

/** A checkerboard in the card's shape, the usual sign of see-through, under wherever the card draws nothing. */
private fun DrawScope.drawSeeThrough(bounds: Rect, corner: CornerRadius) {
    val board = checkerboard(SEE_THROUGH_CELL.toPx().roundToInt().coerceAtLeast(1))
    translate(bounds.left, bounds.top) { drawRoundRect(board, Offset.Zero, bounds.size, corner) }
}

/** A checkerboard whose squares are [cell] pixels wide. It is one picture, repeated: as squares it is thousands of them on a large card. */
private fun checkerboard(cell: Int): Brush {
    checkerboard?.takeIf { it.first == cell }?.let { return it.second }
    val side = cell.toFloat()
    val picture = ImageBitmap(2 * cell, 2 * cell)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(picture), Size(2 * side, 2 * side)) {
        drawRect(SEE_THROUGH_LIGHT)
        drawRect(SEE_THROUGH_DARK, Offset.Zero, Size(side, side))
        drawRect(SEE_THROUGH_DARK, Offset(side, side), Size(side, side))
    }
    return ShaderBrush(ImageShader(picture, TileMode.Repeated, TileMode.Repeated)).also { checkerboard = cell to it }
}

/** The one made last, which every card at the same density has. */
@Volatile
private var checkerboard: Pair<Int, Brush>? = null

private val SEE_THROUGH_LIGHT = Color(0xFF3A3A40)
private val SEE_THROUGH_DARK = Color(0xFF2E2E33)
private val SEE_THROUGH_CELL = 8.dp
private const val SHADOW_DROP = 6f
private const val SHADOW_ALPHA = 0.25f
private const val EDGE_ALPHA = 0.2f
private const val OUTLINE_PAD = 4f
private const val HOVER_STROKE = 1.5f
private const val PICKED_STROKE = 2.5f
private const val OUTLINE_CORNER = 6f
private const val DASH = 6f

// The dark edge on either side of an outline, so it shows on light parts of the card.
private const val OUTLINE_EDGE = 1f
private val OUTLINE_UNDER = Color.Black.copy(alpha = 0.55f)
