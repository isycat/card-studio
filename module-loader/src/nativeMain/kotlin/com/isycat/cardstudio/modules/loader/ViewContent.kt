package com.isycat.cardstudio.modules.loader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import com.isycat.cardstudio.cards.PictureTile
import com.isycat.cardstudio.cards.PlacedPicture
import kotlin.math.ceil

/** A view drawn in the window in squares, so that places far apart that change do not have all between them drawn again. */
internal class ViewContent {
    private val parts = HashMap<IntOffset, ViewPart>()

    fun changed(area: Rect) {
        for ((at, part) in parts) bounds(at).intersect(area).takeUnless { it.isEmpty }?.let(part::changed)
    }

    /** Has [draw] draw each part of the view: what is inside the bounds it is given, the same at each call but for what changed. */
    fun drawOn(scope: DrawScope, draw: DrawScope.(bounds: Rect) -> Unit) {
        val view = Rect(Offset.Zero, scope.size)
        for (y in 0..<ceil(view.height / PART).toInt()) {
            for (x in 0..<ceil(view.width / PART).toInt()) {
                val at = IntOffset(x, y)
                val bounds = bounds(at).intersect(view)
                parts.getOrPut(at) { ViewPart() }.drawOn(scope, bounds) { draw(bounds) }
            }
        }
    }

    private fun bounds(at: IntOffset) = Rect(Offset(at.x * PART, at.y * PART), Size(PART, PART))

    private companion object {
        /** Two tiles of a view, so that few parts are drawn at any size. */
        const val PART = 512f
    }
}

/** The places in the view where [now] shows other pictures than [before], or the same elsewhere. */
internal fun changesBetween(before: List<PlacedPicture>, now: List<PlacedPicture>): List<Rect> {
    if (before == now) return emptyList()
    val (was, are) = before.parts() to now.parts()
    // Parts may lie over each other, so another order is another look.
    if (was.filter { it in are } != are.filter { it in was }) return (was + are).map { it.place }
    return ((was - are) + (are - was)).map { it.place }
}

private data class Part(val tile: PictureTile, val place: Rect, val hole: Rect?)

private fun List<PlacedPicture>.parts() = flatMapTo(LinkedHashSet()) { its -> its.tiles.map { Part(it, its.place(it), its.hole) } }
