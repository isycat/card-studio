package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.cards.PictureTile
import com.isycat.cardstudio.cards.PlacedPicture
import kotlin.math.ceil
import kotlin.math.floor

/**
 * What the preview shows over the card: an outline round the part at [box], in card units, and the part's [name] over it.
 * A ring, as the card's border, is outlined along its [hole] too.
 */
internal data class Outline(val box: Rect, val color: Color, val dashed: Boolean, val name: PartName? = null, val hole: Rect? = null)

/** A name laid out as [text], in [color] on [ground]. */
internal data class PartName(val text: TextLayoutResult, val ground: Color)

/** The [Outline]s as finished pictures, drawn again for another part or once a zoom rests, and not for another place. */
internal class Outlines(private val density: Float) {
    private data class Look(val outline: Outline, val card: Size, val cornerShare: Float, val scale: Float, val inside: Boolean)

    private class Drawn(val tiles: List<PictureTile>, val corner: Offset)

    private val drawn = HashMap<Look, Drawn>()

    /** [outlines] on a card of [card] units where [view] shows it, drawn at [scale]. */
    fun placed(outlines: List<Outline>, card: Size, cornerShare: Float, view: PreviewView, scale: Float): List<PlacedPicture> {
        val times = view.scale / scale
        val origin = view.origin
        val looks = outlines.map { outline ->
            val above = view.toScreen(outline.box).top - (outline.name?.height ?: 0f) - TAG_GAP.value * density
            Look(outline, card, cornerShare, scale, inside = above < view.room.top)
        }
        for (gone in drawn.keys.filter { it !in looks }) drawn.remove(gone)?.tiles?.close()
        return looks.map { look ->
            val its = drawn.getOrPut(look) { look.drawn() }
            PlacedPicture(its.tiles, origin.x + its.corner.x * times, origin.y + its.corner.y * times, times)
        }
    }

    private val PartName.height get() = text.size.height + 2 * TAG_TALL.value * density
    private val PartName.width get() = text.size.width + 2 * TAG_WIDE.value * density

    private fun Look.drawn(): Drawn {
        val box = Rect(outline.box.topLeft * scale, outline.box.size * scale)
        val hole = outline.hole?.let { Rect(it.topLeft * scale, it.size * scale) }
        val gap = TAG_GAP.value * density
        val name = outline.name?.let {
            val at = if (inside) box.topLeft + Offset(gap * 2, gap * 2) else Offset(box.left, box.top - it.height - gap)
            it to Rect(at, Size(it.width, it.height))
        }
        val around = box.inflate(ROOM)
        val bounds = name?.second?.let { tag ->
            Rect(minOf(around.left, tag.left), minOf(around.top, tag.top), maxOf(around.right, tag.right), maxOf(around.bottom, tag.bottom))
        } ?: around
        val corner = Offset(floor(bounds.left), floor(bounds.top))
        val size = IntSize(ceil(bounds.right - corner.x).toInt(), ceil(bounds.bottom - corner.y).toInt())
        val picture = recorded(IntRect(IntOffset.Zero, size), density) {
            translate(-corner.x, -corner.y) {
                val shape: RoundRect = cardShape(Rect(Offset.Zero, card * scale), cornerShare)
                drawPartOutline(box, outline.color, outline.dashed, shape, hole)
                name?.let { (its, place) -> draw(its, place) }
            }
        }
        return Drawn(listOf(paintedTile(picture, IntOffset.Zero, size.width, size.height)), corner).also { picture.close() }
    }

    private fun DrawScope.draw(name: PartName, place: Rect) {
        drawRoundRect(name.ground, place.topLeft, place.size, CornerRadius(place.height / 2))
        drawText(name.text, topLeft = place.topLeft + Offset(TAG_WIDE.toPx(), TAG_TALL.toPx()))
    }

    fun close() {
        drawn.values.forEach { it.tiles.close() }
        drawn.clear()
    }

    private companion object {
        /** An outline is this much larger than the part, with its line. */
        const val ROOM = 10f
        val TAG_GAP = 8.dp
        val TAG_WIDE = 8.dp
        val TAG_TALL = 2.dp
    }
}
