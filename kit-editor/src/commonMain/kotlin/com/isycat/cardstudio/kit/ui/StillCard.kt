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
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** What the preview shows of a card: its [scene] with the print [layers] picked, over [under] ([drawCardGround]), its edge in [edge]. */
internal data class CardLook(
    val scene: PreviewScene,
    val layers: ShownLayers,
    val tags: List<String>,
    val under: Color?,
    val density: Float,
    val edge: Color = Color.Transparent,
    /** The pixels a unit of the card at its full size, 100% in the preview. */
    val full: Float = 1f,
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
    /**
     * The card as [look] is, [scale] pixels a unit, the tiles by their place in the grid. [sketch] is for the next edit.
     * [exact] when it is painted from the pictures themselves.
     */
    private class Still(
        val look: CardLook,
        val scale: Float,
        val tiles: Map<IntOffset, PictureTile>,
        val sketch: Sketch? = null,
        val exact: Boolean = false,
    ) {
        /** What [placed] gives: the same list for the same tiles. */
        val all = tiles.values.toList()

        fun shows(wanted: Wanted) = isOf(wanted) && cellsOf(wanted.area).all { it in tiles }

        fun isOf(wanted: Wanted) = look == wanted.look && scale == wanted.scale
    }

    /** What the preview needs: the part [area] of the card that shows, in pixels of a card [scale] pixels a unit. */
    data class Wanted(val look: CardLook, val scale: Float, val area: IntRect)

    /** The whole card, small enough to keep, for what [near] does not cover. */
    private var whole by mutableStateOf<Still?>(null)

    /** What shows and some way round it, at the preview's scale. */
    private var near by mutableStateOf<Still?>(null)

    /** What showed before a zoom, the lowest first, until [near] has all that shows. */
    private var under by mutableStateOf<List<Still>>(emptyList())

    private val copies = ScreenCopies()

    /** The card in one picture, once it rests: what a zoom shows first. */
    private var merged: MergedCard? = null

    /** Where each of [boxed]'s parts and fields is printed: measuring that draws them, so it is done on [thread] too. */
    private var boxes by mutableStateOf<Map<String, Rect?>>(emptyMap())
    private var boxed: PreviewScene? by mutableStateOf(null)

    /** Whether there is a picture of [look], at any scale. */
    fun has(look: CardLook?): Boolean = near?.look == look

    /** The scale the card was drawn at last. */
    val scale: Float? get() = near?.scale

    /** Whether the next edit finds the card's pictures at this scale. */
    val rested: Boolean get() = near?.sketch != null

    /** Whether nothing is left to be drawn before the next edit or zoom. */
    val settled: Boolean get() = near?.let { it.exact && it.sketch != null && merged?.look == it.look } == true

    /** How many tiles have been painted of what shows, for a test. */
    var painted = 0
        private set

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

    /** Keeps the pictures as the preview needs them, until cancelled. After a zoom the parts nearest to [nearest], in the card's pixels, come first. */
    suspend fun follow(nearest: () -> Offset? = { null }, wanted: () -> Wanted?) {
        snapshotFlow(wanted).conflate().collect { asked ->
            if (asked == null || !drawNear(asked, nearest, wanted)) return@collect
            val still = { wanted()?.look == asked.look }
            if (whole?.look != asked.look && still()) wholeOf(asked.look, still)
            val scene = asked.look.scene
            if (oneThread) return@collect
            if (boxed !== scene && still()) {
                boxes = withContext(thread) { scene.keys().associateWith(scene::printedBox) }
                boxed = scene
            }
            val now = near ?: return@collect
            if (now.sketch == null && wanted() == asked) {
                // The first step of an edit then finds the pictures at this scale.
                val picture = withContext(thread) {
                    recorded(asked.look, asked.scale, asked.look.around(asked), copies).close()
                    copies.make()
                    recorded(asked.look, asked.scale, asked.look.around(asked), copies)
                }
                val sketch = picture.sketched(asked)
                picture.close()
                near = Still(now.look, now.scale, now.tiles, sketch, now.exact)
            }
            if (merged?.look != asked.look && still()) merge(asked.look, still)
        }
    }

    /** Draws what [asked] needs, and says whether that has come to rest, so that there is time for the rest of the card. */
    private suspend fun drawNear(asked: Wanted, nearest: () -> Offset?, wanted: () -> Wanted?): Boolean {
        val before = near
        val needed = { wanted()?.let { it.look == asked.look && it.scale == asked.scale } == true }
        if (before?.shows(asked) != true) {
            val first = when {
                before != null && before.look != asked.look && !oneThread -> {
                    edited(asked, before)
                    true
                }
                // In the browser an edit too: its one thread draws the card itself while that changes.
                before == null || before.isOf(asked) || rests(if (before.look == asked.look) ZOOM_REST else REST, asked, wanted) ->
                    sharpened(asked, nearest, needed)
                else -> false
            }
            // While an edit goes on, as a number is dragged, only what shows is drawn of each step.
            if (!first || !rests(REST, asked, wanted)) return false
        }
        val round = asked.copy(area = asked.look.around(asked))
        return near?.takeIf { it.exact }?.shows(round) == true || drawn(round, needed)
    }

    private fun nearIs(new: Still, below: List<Still> = under) {
        val gone = listOfNotNull(near) + under
        near = new
        under = below
        gone.close()
    }

    /** Frees the tiles that show no more. */
    private fun List<Still>.close() {
        val kept = (under + listOfNotNull(near, whole)).flatMapTo(HashSet()) { it.all }
        flatMapTo(HashSet()) { it.all }.filter { it !in kept }.close()
    }

    /** Waits [time], and says whether the preview still needs [asked] then; not to the end once it does not. */
    private suspend fun rests(time: Duration, asked: Wanted, wanted: () -> Wanted?): Boolean =
        withTimeoutOrNull(time) { snapshotFlow(wanted).first { it != asked } } == null && wanted() == asked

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

    /** Draws the whole of [look], for as long as it is [needed]. */
    private suspend fun wholeOf(look: CardLook, needed: () -> Boolean) {
        val before = whole
        val scale = sqrt(WHOLE_PIXELS / (look.scene.size.width * look.scene.size.height))
        val large = near?.takeIf { near ->
            near.look == look && near.scale >= scale &&
                cellsOf(look.cardArea(near.scale)).all { it in near.tiles }
        }
        if (large != null) {
            whole = large
        } else {
            val picture = withContext(thread) { recorded(look, scale, IntRect.Zero, null) }
            val tiles = HashMap<IntOffset, PictureTile>()
            val all = try {
                paintTiles(picture, cellsOf(look.cardArea(scale)), needed = needed) { tiles += it }
            } finally {
                picture.close()
            }
            if (!all) return tiles.values.close()
            whole = Still(look, scale, tiles)
        }
        listOfNotNull(before).close()
    }

    private suspend fun merge(look: CardLook, needed: () -> Boolean) {
        val scale = MergedCard.scaleOf(look.scene.size, look.full)
        val area = IntRect(0, 0, ceil(look.scene.size.width * scale).toInt(), ceil(look.scene.size.height * scale).toInt())
        val picture =
            withContext(thread) { recorded(area, look.density) { withTransform({ scale(scale, scale, Offset.Zero) }) { look.draw(this) } } }
        try {
            val new = MergedCard.of(look, picture, scale, needed) ?: return
            merged?.close()
            merged = new
        } finally {
            picture.close()
        }
    }

    /**
     * What shows after a zoom, from the card in one picture where there is that: each part shows as it is done, over what showed before. Says
     * whether all of it is done, which it is not once another scale or card is [needed].
     */
    private suspend fun sharpened(asked: Wanted, nearest: () -> Offset?, needed: () -> Boolean): Boolean {
        val before = near
        val has = before?.takeIf { it.isOf(asked) }?.tiles.orEmpty()
        val middle = nearest() ?: asked.area.center.toOffset()
        val cells = cellsOf(asked.area).filter { it !in has }.sortedBy { cell ->
            (Offset((cell.x + HALF) * TILE, (cell.y + HALF) * TILE) - middle).getDistanceSquared()
        }
        // The last whole picture there was, and what was done of a sharper one.
        val below = if (before == null || before.isOf(asked)) under else (under.take(1) + before)
        nearIs(Still(asked.look, asked.scale, has, before?.takeIf { it.isOf(asked) }?.sketch), below)
        val merged = merged?.takeIf { it.look == asked.look }
        val picture = withContext(thread) { recorded(asked.look, asked.scale, IntRect.Zero, null, merged) }
        val all = try {
            paintTiles(picture, cells, needed = needed) { done ->
                painted += done.size
                near?.let { nearIs(Still(it.look, it.scale, it.tiles + done, it.sketch)) }
            }
        } finally {
            picture.close()
        }
        if (all) near?.let { nearIs(it, emptyList()) }
        return all
    }

    /** All that [asked] has, from the pictures themselves. A tile that comes out as there is one already stays that one. */
    private suspend fun drawn(asked: Wanted, needed: () -> Boolean): Boolean {
        val has = near?.takeIf { it.isOf(asked) }
        val exact = has?.takeIf { it.exact }?.tiles.orEmpty()
        val picture = withContext(thread) { recorded(asked.look, asked.scale, IntRect.Zero, null) }
        val new = HashMap<IntOffset, PictureTile>()
        val cells = cellsOf(asked.area)
        var all = false
        try {
            all = paintTiles(picture, cells.filter { it !in exact }, has?.tiles.orEmpty(), needed) {
                painted += it.size
                new += it
            }
        } finally {
            picture.close()
            if (!all) new.values.filter { it !in has?.all.orEmpty() }.close()
        }
        if (all) nearIs(Still(asked.look, asked.scale, exact.filterKeys { it in cells } + new, has?.sketch, exact = true), emptyList())
        return all
    }

    /** A step of an edit: [before] with what changed of what shows. */
    private suspend fun edited(asked: Wanted, before: Still) {
        val area = asked.look.around(asked)
        val picture = withContext(thread) {
            val first = recorded(asked.look, asked.scale, area, copies)
            if (!copies.lacking) return@withContext first
            first.close()
            copies.make()
            recorded(asked.look, asked.scale, area, copies)
        }
        try {
            val sketch = picture.sketched(asked)
            val same = before.sketch?.takeIf {
                before.scale == asked.scale
            }?.let { old -> before.tiles.filterKeys { sketch.same(old, it) } }.orEmpty()
            val new = HashMap<IntOffset, PictureTile>()
            val cells = cellsOf(asked.area).filter { it !in same }
            painted += cells.size
            paintTiles(picture, cells) { new += it }
            nearIs(Still(asked.look, asked.scale, same + new, sketch), emptyList())
        } finally {
            picture.close()
        }
    }

    private suspend fun Picture.sketched(asked: Wanted) = Sketch.of(this, asked.look.around(asked))

    /** [look]'s card at [scale], in its own pixels, its pictures from [copies], which cover [area], or from [merged]. */
    private fun recorded(look: CardLook, scale: Float, area: IntRect, copies: ScreenCopies?, merged: MergedCard? = null): Picture =
        recorded(look.cardArea(scale), look.density) {
            val draw = { look.drawAll(this, scale, merged) }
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
        val gone = under + listOfNotNull(near, whole)
        near = null
        whole = null
        under = emptyList()
        gone.close()
        copies.close()
        merged?.close()
        merged = null
    }

    /** The card with its corner at [origin], [scale] pixels a unit, in a preview of [pane] pixels: the pictures there are of it. */
    fun placed(origin: Offset, scale: Float, pane: IntSize): List<PlacedPicture> {
        val behind = whole
        // After a zoom out and in again the pictures before it are coarser than the whole card.
        val coarse = { still: Still -> behind != null && still.look == behind.look && still.scale < minOf(scale, behind.scale) }
        val sharp = near?.takeIf { !coarse(it) }
        // The pictures are the screen's pixels where the card's corner is on one.
        val at = IntOffset(origin.x.roundToInt(), origin.y.roundToInt())
        // While an edit is drawn, what is near is the newer of the two.
        if (sharp?.covers(Rect(-at.toOffset(), pane.toSize()), scale) == true) return listOf(sharp.placed(at, scale))
        return (listOfNotNull(behind) + under.filterNot(coarse) + listOfNotNull(sharp)).distinct().filter { it.all.isNotEmpty() }
            .map { it.placed(at, scale) }
    }

    private fun Still.placed(at: IntOffset, scale: Float) = PlacedPicture(all, at.x.toFloat(), at.y.toFloat(), scale / this.scale)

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
        const val HALF = 0.5f

        /** How long an edit rests before the card is drawn from its pictures themselves. */
        val REST = 90.milliseconds

        /** The same for a zoom, whose next step stops the drawing. */
        val ZOOM_REST = 16.milliseconds
    }
}

private fun CardLook.cardShape(scale: Float) = cardShape(Rect(Offset.Zero, scene.size * scale), scene.cornerShare)

private fun CardLook.drawAll(scope: DrawScope, scale: Float, merged: MergedCard?) = with(scope) {
    val shape = cardShape(scale)
    drawCardShadow(shape)
    drawGround(this, shape)
    withTransform({ scale(scale, scale, Offset.Zero) }) { if (merged != null) merged.draw(this, scale) else draw(this) }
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
internal fun rememberStillCard(
    thread: CoroutineDispatcher,
    look: CardLook?,
    view: PreviewView,
    pane: IntSize,
    pointer: () -> Offset?,
): StillCard {
    val still = remember(thread) { StillCard(thread) }
    val now by rememberUpdatedState(look)
    val size by rememberUpdatedState(pane)
    LaunchedEffect(still) {
        try {
            still.follow({ pointer()?.let { it - view.origin } }) { wantedOf(now, view, size) }
        } finally {
            still.close()
        }
    }
    return still
}
