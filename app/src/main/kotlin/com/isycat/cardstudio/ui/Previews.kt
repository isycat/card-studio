package com.isycat.cardstudio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.isycat.cardstudio.core.Bleed
import com.isycat.cardstudio.core.CardArea
import com.isycat.cardstudio.core.CardSize
import com.isycat.cardstudio.core.EdgeFill
import com.isycat.cardstudio.core.Fill
import com.isycat.cardstudio.core.FillSource
import com.isycat.cardstudio.core.LayerExporter
import com.isycat.cardstudio.core.Layout
import com.isycat.cardstudio.core.Print
import com.isycat.cardstudio.core.Processing
import com.isycat.cardstudio.core.SheetCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * Screen copies of the card images. Each image can have copies at its full size, 1/2, 1/4 and so on; whatever draws an
 * image asks for the smallest copy at least as big as it's drawn, so zooming in sharpens the sheet and full-resolution
 * pixels only become a texture while they're on screen at that size. Copies are made off the UI thread, and anything
 * that drew with [get] redraws when they're ready. Beyond [BUDGET_BYTES], the least recently drawn copies are dropped,
 * but never one drawn in the last [RECENT_NANOS]: dropping what's on screen would only have it made again, over and
 * over, flickering. A copy that fails (memory running short) is retried a few times.
 */
object Previews {
    private const val BUDGET_BYTES = 1L shl 30
    private const val SMALLEST_EDGE = 128
    private const val BYTES_PER_PIXEL = 4
    private const val RECENT_NANOS = 2_000_000_000L
    private const val RETRY_MILLIS = 1_000L
    private const val MAX_TRIES = 3

    @OptIn(ExperimentalCoroutinesApi::class)
    private val workers = Dispatchers.Default.limitedParallelism(2)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /**
     * One copy: [level] halvings of [image], made ready for drawing with fill ([EdgeFill]) when [squared]. Images
     * compare by identity, like the cards that hold them.
     */
    private data class Key(val image: IdentityBox, val level: Int, val squared: Boolean = false)

    private class IdentityBox(val image: BufferedImage) {
        override fun equals(other: Any?) = other is IdentityBox && other.image === image

        override fun hashCode() = System.identityHashCode(image)
    }

    // Reading the snapshot map is what makes a draw run again when a copy is added; the access-ordered map beside it
    // keeps the least recently drawn copy first. The bookkeeping is locked: drawing and finished copies normally share
    // the UI thread, but tests draw on their own.
    private val lock = Any()
    private val ready = mutableStateMapOf<Key, ImageBitmap>()
    private val drawnAt = HashMap<Key, Long>()
    private val pending = HashSet<Key>()
    private val failures = HashMap<Key, Int>()

    // Bumped to have everything redraw (and so ask again) after a copy failed.
    private var retries by mutableIntStateOf(0)

    // Each image made ready for fill at full size, and its edge colours as bitmaps, while the image is in use. Weak, so
    // they go with it.
    private val fillSources = WeakHashMap<BufferedImage, FillSource>()
    private val fillStrips = mutableStateMapOf<IdentityBox, FillStrips>()

    // Images no card uses any more, whose copies are thrown away as they finish. Weak, so they don't stay in memory.
    private val dropped = Collections.newSetFromMap(WeakHashMap<BufferedImage, Boolean>())
    private var live: Set<BufferedImage> = emptySet()

    // Images kept whatever the cards hold: the processed ones, until [ProcessedPreviews] lets them go.
    private val pinned = Collections.newSetFromMap(IdentityHashMap<BufferedImage, Boolean>())
    private var bytes = 0L

    /**
     * The copy of [image] to draw it [edgePx] screen pixels along its longer side, made ready for fill when [squared]
     * (its corners squared off and soft rim painted over, see [EdgeFill]): the right one when it's ready, otherwise the nearest one that is (asking for the right
     * one), or null when none is yet.
     */
    fun get(image: BufferedImage, edgePx: Float, squared: Boolean = false): ImageBitmap? = synchronized(lock) {
        retries
        val box = IdentityBox(image)
        val wanted = levelFor(image, edgePx)
        lookup(Key(box, wanted, squared))?.let { return@synchronized it }
        request(Key(box, wanted, squared))
        val sharper = (wanted - 1 downTo 0).asSequence()
        val blurrier = (wanted + 1..levelFor(image, SMALLEST_EDGE.toFloat())).asSequence()
        return (sharper + blurrier).firstNotNullOfOrNull { lookup(Key(box, it, squared)) }
    }

    /**
     * [image]'s edge colours for drawing its fill at the size the export does, or null until they're ready: they're made
     * with the copies [get] makes with `squared`.
     */
    fun fillStrips(image: BufferedImage): FillStrips? = synchronized(lock) { fillStrips[IdentityBox(image)] }

    // [image] made ready for fill, made once. Off the UI thread.
    private fun fillSource(image: BufferedImage): FillSource {
        synchronized(lock) { fillSources[image] }?.let { return it }
        val source = EdgeFill.prepare(image)
        synchronized(lock) { fillSources[image] = source }
        return source
    }

    /** True while copies are still being made. */
    val busy: Boolean get() = synchronized(lock) { pending.isNotEmpty() }

    /** Forgets copies of images that are no longer on any card. */
    fun retain(images: Collection<BufferedImage>) = synchronized(lock) {
        val keep = Collections.newSetFromMap(IdentityHashMap<BufferedImage, Boolean>()).apply {
            addAll(images)
            addAll(pinned)
        }
        dropped.addAll(live.filter { it !in keep })
        dropped.removeAll(keep)
        live = keep
        ready.keys.filter { it.image.image !in keep }.forEach { remove(it) }
        failures.keys.removeAll { it.image.image !in keep }
        fillStrips.keys.filter { it.image !in keep }.forEach { fillStrips.remove(it) }
        fillSources.keys.removeAll { it !in keep }
    }

    /** Keeps copies of [image] until [unpin], though no card holds it. */
    fun pin(image: BufferedImage): Unit = synchronized(lock) {
        pinned.add(image)
        dropped.remove(image)
        live = live + image
    }

    /** Forgets [image]'s copies, kept by [pin]. */
    fun unpin(image: BufferedImage): Unit = synchronized(lock) {
        if (!pinned.remove(image)) return@synchronized
        dropped.add(image)
        live = live - image
        ready.keys.filter { it.image.image === image }.forEach { remove(it) }
        failures.keys.removeAll { it.image.image === image }
        fillStrips.remove(IdentityBox(image))
        fillSources.remove(image)
    }

    private fun lookup(key: Key): ImageBitmap? = ready[key]?.also { drawnAt[key] = System.nanoTime() }

    private fun levelFor(image: BufferedImage, edgePx: Float): Int {
        var edge = maxOf(image.width, image.height).toFloat()
        var level = 0
        while (edge / 2 >= maxOf(edgePx, SMALLEST_EDGE.toFloat())) {
            edge /= 2
            level++
        }
        return level
    }

    private fun request(key: Key) {
        if ((failures[key] ?: 0) >= MAX_TRIES || !pending.add(key)) return
        val box = key.image
        scope.launch {
            var strips: FillStrips? = null
            val bitmap =
                runCatching {
                    withContext(workers) {
                        // A copy for fill is halved from the full-size image made ready for fill, so its edges are
                        // the ones the export draws, whatever the zoom.
                        val full =
                            if (key.squared) {
                                fillSource(box.image).also { if (box !in fillStrips) strips = FillStrips(it) }.image
                            } else {
                                box.image
                            }
                        // Immutable, so drawing it uses its pixels as they are (and the GPU keeps them as a texture)
                        // instead of copying the whole image on every draw.
                        scaled(full, key.level).toComposeImageBitmap().also { it.asSkiaBitmap().setImmutable() }
                    }
                }.getOrNull()
            store(key, bitmap, strips)
            if (bitmap == null && box.image !in dropped) {
                delay(RETRY_MILLIS)
                retries++
            }
        }
    }

    /** Keeps a copy [request] made ([bitmap], null when making it failed), unless its image was dropped meanwhile. */
    private fun store(key: Key, bitmap: ImageBitmap?, strips: FillStrips?) {
        val box = key.image
        synchronized(lock) {
            pending.remove(key)
            when {
                box.image in dropped -> {}

                bitmap == null -> failures[key] = (failures[key] ?: 0) + 1

                else -> {
                    strips?.let { if (box !in fillStrips) fillStrips[box] = it }
                    failures.remove(key)
                    ready[key] = bitmap
                    drawnAt[key] = System.nanoTime()
                    bytes += bitmap.width.toLong() * bitmap.height * BYTES_PER_PIXEL
                    trim()
                }
            }
        }
    }

    /** Drops the least recently drawn copies until within budget, keeping any drawn just now. */
    private fun trim() {
        if (bytes <= BUDGET_BYTES) return
        val now = System.nanoTime()
        val oldestFirst = drawnAt.entries.filter { now - it.value > RECENT_NANOS }.sortedBy { it.value }.map { it.key }
        for (key in oldestFirst) {
            if (bytes <= BUDGET_BYTES) break
            remove(key)
        }
    }

    private fun remove(key: Key) {
        drawnAt.remove(key)
        ready.remove(key)?.let { bytes -= it.width.toLong() * it.height * BYTES_PER_PIXEL }
    }

    /** Halves [image] [level] times. Each exact halving averages 2×2 pixels, so text and edges stay clean. */
    private fun scaled(image: BufferedImage, level: Int): BufferedImage {
        var current = image
        repeat(level) {
            val half =
                BufferedImage((current.width / 2).coerceAtLeast(1), (current.height / 2).coerceAtLeast(1), BufferedImage.TYPE_INT_ARGB)
            half.createGraphics().apply {
                setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
                drawImage(current, 0, 0, half.width, half.height, null)
                dispose()
            }
            current = half
        }
        return current
    }
}

/**
 * Draws [image] into the rectangle at [topLeft] of [size], using the sharpest copy that's ready, with its rounded
 * corners [squared] off if asked.
 */
@Suppress("LongParameterList") // Where, how big, and how it's drawn.
fun DrawScope.drawPreview(
    image: BufferedImage,
    topLeft: Offset,
    size: Size,
    alpha: Float = 1f,
    squared: Boolean = false,
    colorFilter: ColorFilter? = null,
) {
    val bitmap = Previews.get(image, maxOf(size.width, size.height), squared) ?: return
    drawImage(
        bitmap,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(bitmap.width, bitmap.height),
        dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha,
        colorFilter = colorFilter,
        // Mipmapped sampling, so a copy drawn smaller than it is still averages its pixels instead of skipping them.
        filterQuality = FilterQuality.Medium,
    )
}

/**
 * A [FillSource]'s edge colours as bitmaps, for the preview to stretch as the export does: [top] and [bottom] one pixel
 * deep, [left] and [right] one pixel wide, and the colours the gaps beyond each corner are mitred from.
 */
class FillStrips(source: FillSource) {
    val top: ImageBitmap = source.strips.top.toComposeImageBitmap()
    val bottom: ImageBitmap = source.strips.bottom.toComposeImageBitmap()
    val left: ImageBitmap = source.strips.left.toComposeImageBitmap()
    val right: ImageBitmap = source.strips.right.toComposeImageBitmap()

    // Each corner's two colours: the horizontal edge's, beyond the corner up or down, and the vertical edge's, sideways.
    private val corners =
        listOf(false, true).flatMap { bottom ->
            listOf(false, true).map { right ->
                (right to bottom) to (source.corner(right, bottom, 0, 1) to source.corner(right, bottom, 1, 0))
            }
        }.toMap()

    /** The colours beyond the corner: the horizontal edge's, then the vertical edge's. */
    fun corner(right: Boolean, bottom: Boolean): Pair<Int, Int> = checkNotNull(corners[right to bottom])
}

/** Where an ARGB pixel's alpha byte starts. */
private const val ALPHA_SHIFT = 24

/**
 * Draws [image] into [bounds] like [drawPreview], made ready for fill (its rounded corners squared off and its soft rim
 * painted over, as [EdgeFill] does), then stretches its edge colours outward to fill [fillTo], the way the export fills
 * the gaps between cards: the same colours, read from the full-size image, at any zoom.
 */
fun DrawScope.drawPreviewFilled(image: BufferedImage, bounds: Rect, fillTo: Rect, alpha: Float = 1f, colorFilter: ColorFilter? = null) {
    drawPreview(image, bounds.topLeft, bounds.size, alpha, squared = true, colorFilter = colorFilter)
    val strips = Previews.fillStrips(image) ?: return
    // Whole screen pixels, so the strips butt up against the image and each other without seams.
    val x0 = fillTo.left.roundToInt()
    val y0 = fillTo.top.roundToInt()
    val x1 = bounds.left.roundToInt()
    val y1 = bounds.top.roundToInt()
    val x2 = x1 + bounds.width.roundToInt()
    val y2 = y1 + bounds.height.roundToInt()
    val x3 = fillTo.right.roundToInt()
    val y3 = fillTo.bottom.roundToInt()

    fun strip(bitmap: ImageBitmap, left: Int, top: Int, right: Int, bottom: Int) {
        if (right <= left || bottom <= top) return
        drawImage(
            bitmap,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(bitmap.width, bitmap.height),
            dstOffset = IntOffset(left, top),
            dstSize = IntSize(right - left, bottom - top),
            alpha = alpha,
            colorFilter = colorFilter,
            // Averaged along the edge as the card's own copy is; across it, there's only the one pixel.
            filterQuality = FilterQuality.Medium,
        )
    }
    strip(strips.left, x0, y1, x1, y2)
    strip(strips.right, x2, y1, x3, y2)
    strip(strips.top, x1, y0, x2, y1)
    strip(strips.bottom, x1, y2, x2, y3)

    // Each corner: the horizontal edge's colour beyond it and the vertical edge's beside it, split on the diagonal.
    fun corner(right: Boolean, bottom: Boolean, outer: Offset, inner: Offset) {
        if (outer.x == inner.x || outer.y == inner.y) return
        val (horizontal, vertical) = strips.corner(right, bottom)
        val far = Offset(inner.x, outer.y) // beyond the corner, up or down
        fun triangle(colour: Int, a: Offset, b: Offset, c: Offset) {
            if (colour ushr ALPHA_SHIFT == 0) return
            val path = Path().apply {
                moveTo(a.x, a.y)
                lineTo(b.x, b.y)
                lineTo(c.x, c.y)
                close()
            }
            drawPath(path, Color(colour), alpha = alpha, colorFilter = colorFilter)
        }
        // The vertical edge's colour under the whole corner, then the horizontal edge's over its half, so there's no seam
        // on the diagonal; where the horizontal edge has no colour, the vertical edge's half alone.
        if (horizontal ushr ALPHA_SHIFT == 0) {
            triangle(vertical, inner, Offset(outer.x, inner.y), outer)
        } else if (vertical ushr ALPHA_SHIFT != 0) {
            drawRect(
                Color(vertical),
                Offset(minOf(outer.x, inner.x), minOf(outer.y, inner.y)),
                Size(kotlin.math.abs(outer.x - inner.x), kotlin.math.abs(outer.y - inner.y)),
                alpha = alpha,
                colorFilter = colorFilter,
            )
        }
        triangle(horizontal, inner, far, outer)
    }
    corner(false, false, Offset(x0.toFloat(), y0.toFloat()), Offset(x1.toFloat(), y1.toFloat()))
    corner(true, false, Offset(x3.toFloat(), y0.toFloat()), Offset(x2.toFloat(), y1.toFloat()))
    corner(false, true, Offset(x0.toFloat(), y3.toFloat()), Offset(x1.toFloat(), y2.toFloat()))
    corner(true, true, Offset(x3.toFloat(), y3.toFloat()), Offset(x2.toFloat(), y2.toFloat()))
}

/** An image scaled to fill this composable's bounds (callers keep its aspect ratio). */
@Composable
fun PreviewImage(image: BufferedImage, modifier: Modifier = Modifier) {
    Canvas(modifier) { drawPreview(image, Offset.Zero, size) }
}

/**
 * Card images processed as they print (opacity, dithering, depth), for the preview to draw what the export will: each
 * rendered at full size with its card's bleed by [LayerExporter.renderCard] and processed, off the UI thread, then
 * drawn through [Previews] like any image. A newer version of one (its settings changed) replaces the older as soon as
 * it's ready, and is drawn in the meantime. Beyond [BUDGET_BYTES] the least recently drawn are dropped, but never one
 * drawn in the last [RECENT_NANOS].
 */
object ProcessedPreviews {
    private const val BUDGET_BYTES = 768L shl 20
    private const val BYTES_PER_PIXEL = 4
    private const val RECENT_NANOS = 2_000_000_000L

    @OptIn(ExperimentalCoroutinesApi::class)
    private val worker = Dispatchers.Default.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Where one card's image lands, which its processed versions share: everything but the processing. */
    private data class Slot(
        val image: IdentityKey,
        val card: SheetCard,
        val width: Int,
        val height: Int,
        val bleed: Bleed,
        val dx: Int,
        val dy: Int,
        val filled: Boolean,
    )

    private data class Key(val slot: Slot, val processing: Processing)

    private class IdentityKey(val image: BufferedImage) {
        override fun equals(other: Any?) = other is IdentityKey && other.image === image

        override fun hashCode() = System.identityHashCode(image)
    }

    private val lock = Any()
    private val ready = mutableStateMapOf<Key, BufferedImage>()
    private val drawnAt = HashMap<Key, Long>()
    private val wanted = HashMap<Slot, Key>()
    private val failed = HashSet<Key>()
    private var bytes = 0L

    /**
     * [image] on the card [card] in [area] of [layout], processed with [processing] and with its bleed, ready to draw
     * at the bleed's top left; or the last version ready for that spot while this one is made, or null when there's
     * none yet.
     */
    @Suppress("LongParameterList") // What renderCard needs, and the processing.
    fun get(layout: Layout, area: CardArea, image: BufferedImage, card: SheetCard, processing: Processing, fill: Fill?): BufferedImage? =
        synchronized(lock) {
            val placement = layout.placements.first { it.cardIndex == area.cardIndex }
            val size = card.scaled(CardSize(image.width, image.height))
            val slot =
                Slot(
                    IdentityKey(image),
                    card,
                    area.width,
                    area.height,
                    area.bleed,
                    layout.imageX(placement, size.widthPx) - (area.left - area.bleed.left),
                    layout.imageY(placement, size.heightPx) - (area.top - area.bleed.top),
                    fill != null,
                )
            val key = Key(slot, processing)
            ready[key]?.let {
                drawnAt[key] = System.nanoTime()
                return@synchronized it
            }
            if (key !in failed && wanted[slot] != key) {
                wanted[slot] = key
                scope.launch { make(key, layout, area, fill) }
            }
            ready.entries.firstOrNull { it.key.slot == slot }?.also { drawnAt[it.key] = System.nanoTime() }?.value
        }

    /** True while processed images are still being made. */
    val busy: Boolean get() = synchronized(lock) { wanted.values.any { it !in ready && it !in failed } }

    /** Forgets processed versions of images no card holds any more. */
    fun retain(images: Collection<BufferedImage>) = synchronized(lock) {
        val keep = Collections.newSetFromMap(IdentityHashMap<BufferedImage, Boolean>()).apply { addAll(images) }
        ready.keys.filter { it.slot.image.image !in keep }.forEach(::remove)
        wanted.keys.removeAll { it.image.image !in keep }
        failed.removeAll { it.slot.image.image !in keep }
    }

    private suspend fun make(key: Key, layout: Layout, area: CardArea, fill: Fill?) {
        val image =
            withContext(worker) {
                // Settings typed a keystroke at a time ask for many versions; only the latest asked for is made.
                if (synchronized(lock) { wanted[key.slot] != key }) return@withContext null
                runCatching { LayerExporter.renderCard(layout, area, Print(key.slot.image.image, key.processing), key.slot.card, fill) }
                    .onFailure { synchronized(lock) { failed += key } }
                    .getOrNull()
            } ?: return
        synchronized(lock) {
            if (wanted[key.slot] != key) return
            ready.keys.filter { it.slot == key.slot }.forEach(::remove)
            ready[key] = image
            drawnAt[key] = System.nanoTime()
            bytes += image.width.toLong() * image.height * BYTES_PER_PIXEL
            Previews.pin(image)
            trim()
        }
    }

    private fun trim() {
        if (bytes <= BUDGET_BYTES) return
        val now = System.nanoTime()
        val oldestFirst = drawnAt.entries.filter { now - it.value > RECENT_NANOS }.sortedBy { it.value }.map { it.key }
        for (key in oldestFirst) {
            if (bytes <= BUDGET_BYTES) break
            remove(key)
        }
    }

    private fun remove(key: Key) {
        drawnAt.remove(key)
        if (wanted[key.slot] == key) wanted.remove(key.slot)
        ready.remove(key)?.let {
            bytes -= it.width.toLong() * it.height * BYTES_PER_PIXEL
            Previews.unpin(it)
        }
    }
}
