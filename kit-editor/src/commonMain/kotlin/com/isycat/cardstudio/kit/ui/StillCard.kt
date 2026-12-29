package com.isycat.cardstudio.kit.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.unit.toSize
import com.isycat.cardstudio.cards.PictureTile
import com.isycat.cardstudio.cards.PlacedPicture
import com.isycat.cardstudio.kit.pictures.ScreenCopies
import com.isycat.cardstudio.kit.platform.oneThread
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Picture
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.milliseconds

/** What the preview shows of a card: its [scene] with the print [layers] picked, over [under] ([drawCardGround]), its edge in [edge]. */
internal data class CardLook(
    val scene: PreviewScene,
    val layers: ShownLayers,
    val tags: List<String>,
    val under: Color?,
    val density: Float,
    val edge: Color = Color.Transparent,
) {
    fun drawGround(scope: DrawScope, shape: RoundRect) = scope.drawCardGround(shape, under)

    fun draw(scope: DrawScope) {
        if (layers.card) scene.draw(scope, null)
        layers.shownOf(tags).forEach { tag -> scene.draw(scope, tag) }
    }
}

/**
 * The card as pictures of the screen's own pixels, drawn on [thread] beside the interface's. Drawing a card takes a tenth
 * of a second or more (pictures much larger than the screen, outlined text), so panning, zooming and pointing move these
 * pictures and never draw the card. After a zoom or a change the picture before it shows until the new one is ready.
 *
 * The pictures are tiles of one grid. A step of an edit paints only those that show and come out otherwise than before, from
 * the card's pictures kept at this scale ([ScreenCopies]). Once the edit rests, all are painted from the pictures themselves.
 */
internal class StillCard(private val thread: CoroutineDispatcher) {
    /** The card as [look] is, [scale] pixels a unit, the tiles by their place in the grid. [sketch] is for the next edit. */
    private class Still(val look: CardLook, val scale: Float, val tiles: Map<IntOffset, PictureTile>, val sketch: Sketch? = null) {
        fun shows(wanted: Wanted) = look == wanted.look && scale == wanted.scale && cellsOf(wanted.area).all { it in tiles }
    }

    /** What the preview needs: the part [area] of the card that shows, in pixels of a card [scale] pixels a unit. */
    data class Wanted(val look: CardLook, val scale: Float, val area: IntRect)

    /** The whole card, small enough to keep, for what [near] does not cover. */
    private var whole by mutableStateOf<Still?>(null)

    /** What shows and some way round it, at the preview's scale. */
    private var near by mutableStateOf<Still?>(null)

    private val copies = ScreenCopies()
    private val sketchCopies = ScreenCopies()

    /** Where each of [boxed]'s parts and fields is printed: measuring that draws them, so it is done on [thread] too. */
    private var boxes by mutableStateOf<Map<String, Rect?>>(emptyMap())
    private var boxed: PreviewScene? by mutableStateOf(null)

    /** Whether there is a picture of [look], at any scale. */
    fun has(look: CardLook?): Boolean = near?.look == look

    /** The scale the card was drawn at last. */
    val scale: Float? get() = near?.scale

    /** Whether the next edit finds the card's pictures at this scale. */
    val rested: Boolean get() = near?.sketch != null

    /** Whether the card shows as [wanted], pixel for pixel. */
    fun ready(wanted: Wanted): Boolean = near?.shows(wanted) == true

    /** [scene], whose [PreviewScene.printedBox] takes no time. */
    fun measured(scene: PreviewScene): PreviewScene {
        if (oneThread) return scene
        val known = boxes.takeIf { boxed === scene }
        return object : PreviewScene by scene {
            override fun printedBox(key: String): Rect? =
                if (known != null && key in known) known[key] else scene.hits?.of(key)?.rect() ?: scene.boundsOf(key)
        }
    }

    /** Keeps the pictures as the preview needs them, until cancelled. */
    suspend fun follow(wanted: () -> Wanted?) {
        snapshotFlow(wanted).conflate().collect { asked ->
            if (asked == null || !drawNear(asked, wanted)) return@collect
            val still = { wanted()?.look == asked.look }
            if (whole?.look != asked.look && still()) wholeIs(withContext(thread) { asked.look.whole() })
            val scene = asked.look.scene
            if (oneThread) return@collect
            if (boxed !== scene && still()) {
                boxes = withContext(thread) { scene.keys().associateWith(scene::printedBox) }
                boxed = scene
            }
            val now = near ?: return@collect
            if (now.sketch == null && wanted() == asked) {
                // The first step of an edit then finds the pictures at this scale.
                val sketch = withContext(thread) {
                    recorded(asked.look, asked.scale, asked.look.around(asked), copies).close()
                    copies.make()
                    sketchOf(asked.look, asked.scale)
                }
                near = Still(now.look, now.scale, now.tiles, sketch)
            }
        }
    }

    /** Draws what [asked] needs, and says whether that has come to rest, so that there is time for the rest of the card. */
    private suspend fun drawNear(asked: Wanted, wanted: () -> Wanted?): Boolean {
        val before = near
        val shows = before?.shows(asked) == true
        if (!shows && before?.waits(asked) == true && !rests(asked, wanted)) return false
        val step = !shows && before != null && before.look != asked.look && !oneThread
        if (step) nearIs(withContext(thread) { asked.look.edited(asked, before) })
        // While an edit goes on, as a number is dragged, only what shows is drawn of each step.
        if (step && !rests(asked, wanted)) return false
        if (step ||
            near?.shows(asked.copy(area = asked.look.around(asked))) != true
        ) {
            nearIs(withContext(thread) { asked.look.drawn(asked) })
        }
        return true
    }

    /**
     * Whether [asked] is drawn only once it rests: at another scale, or in the browser an edit, whose one thread draws the
     * card itself while it changes.
     */
    private fun Still.waits(asked: Wanted) = if (look == asked.look) scale != asked.scale else oneThread

    private fun nearIs(new: Still) {
        val before = near
        near = new
        before?.close(new, whole)
    }

    private fun wholeIs(new: Still) {
        val before = whole
        whole = new
        before?.close(new, near)
    }

    /** Frees the tiles that none of [others] has. */
    private fun Still.close(vararg others: Still?) {
        val kept = others.flatMapTo(HashSet()) { it?.tiles?.values.orEmpty() }
        tiles.values.filter { it !in kept }.close()
    }

    /** Waits [REST], and says whether the preview still needs [asked] then; not to the end once it does not. */
    private suspend fun rests(asked: Wanted, wanted: () -> Wanted?): Boolean =
        withTimeoutOrNull(REST) { snapshotFlow(wanted).first { it != asked } } == null && wanted() == asked

    private fun PreviewScene.keys() = (drawings + hits?.fields.orEmpty().map { it.id }).distinct()

    /** The whole card where that is not too large, else what shows and as much again round it. */
    private fun CardLook.around(asked: Wanted): IntRect {
        val card = cardArea(asked.scale)
        if (card.width.toLong() * card.height <= MOST_PIXELS) return card
        val more = IntSize(asked.area.width / 4, asked.area.height / 4)
        return IntRect(
            asked.area.left - more.width,
            asked.area.top - more.height,
            asked.area.right + more.width,
            asked.area.bottom + more.height,
        ).intersect(card)
    }

    private suspend fun CardLook.whole(): Still {
        near?.takeIf { near -> near.look == this && cellsOf(cardArea(near.scale)).all { it in near.tiles } }?.let { return it }
        val scale = sqrt(WHOLE_PIXELS / (scene.size.width * scene.size.height))
        return Still(this, scale, tiles(scale, cellsOf(cardArea(scale)), null))
    }

    /** What is round [asked], from the pictures themselves. A tile that comes out as there is one already stays that one. */
    private suspend fun CardLook.drawn(asked: Wanted): Still {
        val has = near?.takeIf { it.scale == asked.scale }
        val new = tiles(asked.scale, cellsOf(around(asked)), null)
        val same = new.mapValues { (cell, tile) ->
            has?.tiles?.get(cell)?.takeIf { it.image.samePixels(tile.image) }?.also { tile.image.close() } ?: tile
        }
        return Still(this, asked.scale, same, has?.takeIf { it.look == this }?.sketch)
    }

    /** A step of an edit: [before] with what changed of what shows. */
    private suspend fun CardLook.edited(asked: Wanted, before: Still): Still {
        val sketch = sketchOf(this, asked.scale)
        val same = if (before.scale != asked.scale ||
            before.sketch == null
        ) {
            emptyMap()
        } else {
            before.tiles.filterKeys { sketch.same(before.sketch, it) }
        }
        val new = tiles(asked.scale, cellsOf(asked.area).filter { it !in same }, copies, around(asked))
        return Still(this, asked.scale, same + new, sketch)
    }

    /** The tiles at [cells] of the card at [scale], its pictures from [copies], which cover [area]. */
    private suspend fun CardLook.tiles(
        scale: Float,
        cells: List<IntOffset>,
        copies: ScreenCopies?,
        area: IntRect = IntRect.Zero,
    ): Map<IntOffset, PictureTile> {
        if (cells.isEmpty()) return emptyMap()
        var picture = recorded(this, scale, area, copies)
        if (copies?.lacking == true) {
            picture.close()
            copies.make()
            picture = recorded(this, scale, area, copies)
        }
        try {
            return paintedTiles(
                picture,
                cells.map {
                    IntOffset(it.x * TILE, it.y * TILE)
                },
            ).zip(cells) { tile, cell -> cell to tile }.toMap()
        } finally {
            picture.close()
        }
    }

    private suspend fun sketchOf(look: CardLook, scale: Float): Sketch {
        val small = scale / SKETCH
        val area = look.cardArea(scale).let { IntRect(it.left / SKETCH, it.top / SKETCH, it.right / SKETCH + 1, it.bottom / SKETCH + 1) }
        val picture = recorded(look, small, area, sketchCopies)
        if (sketchCopies.lacking) sketchCopies.make()
        return try {
            Sketch.of(picture, area)
        } finally {
            picture.close()
        }
    }

    /** [look]'s card at [scale], in its own pixels, its pictures from [copies], which cover [area]. */
    private fun recorded(look: CardLook, scale: Float, area: IntRect, copies: ScreenCopies?): Picture =
        recorded(look.cardArea(scale), look.density) {
            val draw = { look.drawAll(this, scale) }
            if (copies ==
                null
            ) {
                draw()
            } else {
                copies.on(drawContext.canvas.nativeCanvas, IRect.makeLTRB(area.left, area.top, area.right, area.bottom), draw)
            }
        }

    /** Frees the pictures, which are nothing to the garbage collector and much to the computer. */
    fun close() {
        near?.close(whole)
        whole?.close()
        copies.close()
        sketchCopies.close()
        near = null
        whole = null
    }

    /** The card with its corner at [origin], [scale] pixels a unit, in a preview of [pane] pixels: the pictures there are of it. */
    fun placed(origin: Offset, scale: Float, pane: IntSize): List<PlacedPicture> {
        val sharp = near
        val behind = whole
        // The pictures are the screen's pixels where the card's corner is on one.
        val at = IntOffset(origin.x.roundToInt(), origin.y.roundToInt())
        val over = sharp?.placed(at, scale)
        // While an edit is drawn, what is near is the newer of the two.
        if (behind == null || behind === sharp ||
            sharp?.covers(Rect(-at.toOffset(), pane.toSize()), scale) == true
        ) {
            return listOfNotNull(over)
        }
        return listOfNotNull(behind.placed(at, scale), over)
    }

    private fun Still.placed(at: IntOffset, scale: Float) =
        PlacedPicture(tiles.values.toList(), at.x.toFloat(), at.y.toFloat(), scale / this.scale)

    /** Whether it has all of the card that [pane] shows, at [scale] a unit. */
    private fun Still.covers(pane: Rect, scale: Float): Boolean {
        val shown = pane.intersect(Rect(Offset.Zero, look.scene.size * scale))
        val times = this.scale / scale
        return shown.isEmpty || cellsOf(shown.topLeft * times, shown.bottomRight * times).all { it in tiles }
    }

    private companion object {
        /** A preview at most this large has the whole card in tiles: 4 bytes a pixel. */
        const val MOST_PIXELS = 8_000_000L
        const val WHOLE_PIXELS = 1_500_000f

        /** How long a zoom rests before the card is drawn at its scale. */
        val REST = 90.milliseconds
    }
}

private fun CardLook.cardShape(scale: Float) = cardShape(Rect(Offset.Zero, scene.size * scale), scene.cornerShare)

private fun CardLook.drawAll(scope: DrawScope, scale: Float) = with(scope) {
    val shape = cardShape(scale)
    drawCardShadow(shape)
    drawGround(this, shape)
    withTransform({ scale(scale, scale, Offset.Zero) }) { draw(this) }
    drawCardEdge(shape, edge)
}

private fun cellsOf(from: Offset, to: Offset) =
    cellsOf(IntRect(floor(from.x).toInt(), floor(from.y).toInt(), ceil(to.x).toInt(), ceil(to.y).toInt()))

/** The places in the grid of tiles that [area] is on. */
internal fun cellsOf(area: IntRect): List<IntOffset> {
    if (area.isEmpty) return emptyList()
    val columns = area.left.floorDiv(TILE)..(area.right - 1).floorDiv(TILE)
    val rows = area.top.floorDiv(TILE)..(area.bottom - 1).floorDiv(TILE)
    return rows.flatMap { y -> columns.map { x -> IntOffset(x, y) } }
}

/** What is round a card, in pixels: its edge and its shadow. */
private const val ROUND = 12

/** The pixels of the whole card at [scale], with what is round it. */
private fun CardLook.cardArea(scale: Float) =
    IntRect(-ROUND, -ROUND, ceil(scene.size.width * scale).toInt() + ROUND, ceil(scene.size.height * scale).toInt() + ROUND)

/** What of [look] shows in [view], in a preview of [pane] pixels; null while there is nothing to show. */
internal fun wantedOf(look: CardLook?, view: PreviewView, pane: IntSize): StillCard.Wanted? {
    if (look == null || pane.toSize().isEmpty() || view.room.isEmpty) return null
    val scale = view.scale
    val card = Rect(Offset.Zero, look.scene.size * scale)
    val shown = Rect(-view.origin, pane.toSize()).intersect(card)
    if (shown.isEmpty) return StillCard.Wanted(look, scale, IntRect.Zero)
    val area = IntRect(floor(shown.left).toInt(), floor(shown.top).toInt(), ceil(shown.right).toInt(), ceil(shown.bottom).toInt())
    return StillCard.Wanted(look, scale, area)
}

/** The pictures of what [view] shows of [look], kept in step with both. */
@Composable
internal fun rememberStillCard(thread: CoroutineDispatcher, look: CardLook?, view: PreviewView, pane: IntSize): StillCard {
    val still = remember(thread) { StillCard(thread) }
    val now by rememberUpdatedState(look)
    val size by rememberUpdatedState(pane)
    LaunchedEffect(still) {
        try {
            still.follow { wantedOf(now, view, size) }
        } finally {
            still.close()
        }
    }
    return still
}
