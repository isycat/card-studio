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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.unit.toSize
import com.isycat.cardstudio.cards.PictureTile
import com.isycat.cardstudio.cards.PlacedPicture
import com.isycat.cardstudio.kit.platform.oneThread
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
 * of a second or more (pictures much larger than the screen, outlined text), so panning, zooming and pointing draw these
 * pictures, never the card. After a zoom or a change the picture before it shows until the new one is ready.
 */
internal class StillCard(private val thread: CoroutineDispatcher) {
    /** The part [area] of the card, in pixels of a card [scale] pixels a unit, as [look] is. */
    private class Still(val look: CardLook, val scale: Float, val area: IntRect, val tiles: List<PictureTile>) {
        fun shows(wanted: Wanted) = look == wanted.look && scale == wanted.scale &&
            area.left <= wanted.area.left && area.top <= wanted.area.top &&
            area.right >= wanted.area.right && area.bottom >= wanted.area.bottom
    }

    /** What the preview needs: the part [area] of the card that shows, in pixels of a card [scale] pixels a unit. */
    data class Wanted(val look: CardLook, val scale: Float, val area: IntRect)

    /** The whole card, small enough to keep, for what [near] does not cover. */
    private var whole by mutableStateOf<Still?>(null)

    /** What shows and some way round it, at the preview's scale. */
    private var near by mutableStateOf<Still?>(null)

    /** Where each of [boxed]'s parts and fields is printed: measuring that draws them, so it is done on [thread] too. */
    private var boxes by mutableStateOf<Map<String, Rect?>>(emptyMap())
    private var boxed: PreviewScene? by mutableStateOf(null)

    /** Whether there is a picture of [look], at any scale. */
    fun has(look: CardLook?): Boolean = near?.look == look

    /** The scale the card was drawn at last. */
    val scale: Float? get() = near?.scale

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
            if (whole?.look != asked.look && wanted()?.look == asked.look) {
                val new = withContext(thread) { asked.look.whole() }
                val old = whole
                whole = new
                old?.takeIf { it !== near }?.tiles?.close()
            }
            val scene = asked.look.scene
            if (!oneThread && boxed !== scene && wanted()?.look == asked.look) {
                boxes = withContext(thread) { scene.keys().associateWith(scene::printedBox) }
                boxed = scene
            }
        }
    }

    /** Draws what [asked] needs, and says whether that has come to rest, so that there is time for the rest of the card. */
    private suspend fun drawNear(asked: Wanted, wanted: () -> Wanted?): Boolean {
        val before = near
        val edited = before != null && before.look != asked.look
        if (before?.shows(asked) != true) {
            if (before?.waits(asked) == true && !rests(asked, wanted)) return false
            val each = edited && !oneThread
            val area = if (each) asked.look.showing(asked) else asked.look.around(asked)
            nearIs(withContext(thread) { asked.look.still(asked.scale, area) })
            // While an edit goes on, as a number is dragged, only what shows is drawn of each step.
            if (each && !rests(asked, wanted)) return false
        }
        val around = asked.look.around(asked)
        // Only an edit leaves out what is round the preview.
        if (near?.area == asked.look.showing(asked) &&
            near?.area != around
        ) {
            nearIs(withContext(thread) { asked.look.still(asked.scale, around) })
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
        before?.takeIf { it !== whole }?.tiles?.close()
    }

    /** Waits [REST], and says whether the preview still needs [asked] then; not to the end once it does not. */
    private suspend fun rests(asked: Wanted, wanted: () -> Wanted?): Boolean =
        withTimeoutOrNull(REST) { snapshotFlow(wanted).first { it != asked } } == null && wanted() == asked

    private fun PreviewScene.keys() = (drawings + hits?.fields.orEmpty().map { it.id }).distinct()

    /** What shows, with the shadow and the edge there. */
    private fun CardLook.showing(asked: Wanted) = asked.area.inflate(ROUND).intersect(cardArea(asked.scale))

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
        near?.takeIf { it.look == this && it.area == cardArea(it.scale) }?.let { return it }
        val scale = sqrt(WHOLE_PIXELS / (scene.size.width * scene.size.height))
        return still(scale, cardArea(scale))
    }

    private suspend fun CardLook.still(scale: Float, area: IntRect): Still {
        val size = IntSize(area.width.coerceAtLeast(1), area.height.coerceAtLeast(1))
        val picture = recorded(size, density) {
            translate(-area.left.toFloat(), -area.top.toFloat()) {
                val shape = cardShape(scene.size.toRect(scale), scene.cornerShare)
                drawCardShadow(shape)
                drawGround(this, shape)
                withTransform({ scale(scale, scale, Offset.Zero) }) { draw(this) }
                drawCardEdge(shape, edge)
            }
        }
        try {
            return Still(this, scale, area, paintedTiles(picture, size))
        } finally {
            picture.close()
        }
    }

    /** Frees the pictures, which are nothing to the garbage collector and much to the computer. */
    fun close() {
        setOfNotNull(near, whole).forEach { it.tiles.close() }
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
        val shown = Rect(-at.toOffset(), pane.toSize())
        // While an edit is drawn, what is near is the newer of the two.
        if (behind == null || behind === sharp || sharp?.covers(shown, scale) == true) return listOfNotNull(over)
        // Pictures at another scale take long to draw: nothing is drawn under the other one.
        val hole = sharp?.let {
            Rect(
                it.area.topLeft.toOffset() * (scale / it.scale) + at.toOffset(),
                it.area.size.toSize() * (scale / it.scale),
            )
        }
        return listOfNotNull(behind.placed(at, scale).copy(hole = hole), over)
    }

    private fun Still.placed(at: IntOffset, scale: Float): PlacedPicture {
        val times = scale / this.scale
        return PlacedPicture(tiles, at.x + area.left * times, at.y + area.top * times, times)
    }

    /** Whether it has all of the card that [pane] shows, at [scale] a unit. */
    private fun Still.covers(pane: Rect, scale: Float): Boolean {
        val shown = pane.intersect(look.scene.size.toRect(scale))
        val times = scale / this.scale
        return shown.isEmpty || (
            shown.left >= area.left * times - 1 && shown.top >= area.top * times - 1 &&
                shown.right <= area.right * times + 1 && shown.bottom <= area.bottom * times + 1
            )
    }

    private companion object {
        /** A preview at most this large has the whole card in one picture: 4 bytes a pixel. */
        const val MOST_PIXELS = 8_000_000L
        const val WHOLE_PIXELS = 1_500_000f

        /** How long a zoom rests before the card is drawn at its scale. */
        val REST = 90.milliseconds
    }
}

/** What is round a card, in pixels: its edge and its shadow. */
private const val ROUND = 12

/** The pixels of the whole card at [scale], with what is round it. */
private fun CardLook.cardArea(scale: Float) =
    IntRect(-ROUND, -ROUND, ceil(scene.size.width * scale).toInt() + ROUND, ceil(scene.size.height * scale).toInt() + ROUND)

private fun Size.toRect(scale: Float) = Rect(0f, 0f, width * scale, height * scale)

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
