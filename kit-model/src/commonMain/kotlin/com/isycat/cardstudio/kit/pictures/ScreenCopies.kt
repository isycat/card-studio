package com.isycat.cardstudio.kit.pictures

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.round

/**
 * Pictures as the preview draws them, kept at the screen's own pixels. A frame layer is several times the screen's size, and
 * reducing it takes most of the time a card takes to draw. An edit moves few of them, so each step of it copies pixels.
 * Only for what is drawn on a canvas in [on]: an export is always drawn from the whole pictures.
 */
class ScreenCopies {
    /** A picture drawn from [from] to a place that lies [left], [top] past a pixel's corner, [width] by [height] pixels. */
    private data class Key(
        val image: Image,
        val from: Rect,
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float,
        /** The part of the place that is shown, from its corner. */
        val cut: IRect,
    ) {
        val pixels get() = cut.width.toLong() * cut.height
    }

    private class Copy(val image: Image)

    private val copies = HashMap<Key, Copy>()
    private val used = HashSet<Key>()

    /** What the last drawing would have used, and the one before it. */
    private var missing = LinkedHashMap<Key, SamplingMode>()
    private var before = emptySet<Key>()
    private var canvas: Canvas? = null
    private var area = IRect.makeWH(0, 0)

    /** Draws with [draw] on [canvas], of whose pixels only those in [area] are shown, from the copies there are. */
    fun <T> on(canvas: Canvas, area: IRect, draw: () -> T): T {
        this.canvas = canvas
        this.area = area
        before = missing.keys
        missing = LinkedHashMap()
        used.clear()
        current = this
        try {
            return draw()
        } finally {
            current = null
            this.canvas = null
        }
    }

    /** Whether the last two drawings lacked the same copy: worth making before a third. */
    val lacking: Boolean get() = missing.keys.any { it in before }

    /** Makes the copies the last drawing lacked, on several threads, and lets go those it did not use. */
    suspend fun make() {
        copies.keys.filter { it !in used }.forEach { copies.remove(it)?.image?.close() }
        var room = MOST_PIXELS - copies.keys.sumOf { it.pixels }
        val wanted = missing.entries.filter { (key) -> key.pixels <= room && true.also { room -= key.pixels } }
        val made = coroutineScope {
            wanted.map { (key, sampling) -> async(Dispatchers.Default) { key to copied(key, sampling) } }.awaitAll()
        }
        for ((key, copy) in made) if (copy != null) copies[key] = copy
        missing = LinkedHashMap()
    }

    fun close() {
        copies.values.forEach { it.image.close() }
        copies.clear()
    }

    /** Draws [image] from its copy, or notes that it lacks one and says no. */
    internal fun draw(image: Image, from: Rect, to: Rect, sampling: SamplingMode, paint: Paint?): Boolean {
        val canvas = checkNotNull(canvas)
        val place = canvas.placeOf(to)?.takeIf { keeps(paint) && it.width >= 1 && it.height >= 1 }
        // One that is hardly reduced is as fast drawn from itself.
        if (place == null || from.width * from.height < place.width * place.height * WORTH) return false
        val x = floor(place.left).toInt()
        val y = floor(place.top).toInt()
        val shown = IRect.makeLTRB(x, y, ceil(place.right).toInt(), ceil(place.bottom).toInt()).intersect(area) ?: return true
        val key = Key(image, from, near(place.left - x), near(place.top - y), near(place.width), near(place.height), shown.offset(-x, -y))
        val copy = copies[key]
        if (copy == null) {
            missing[key] = sampling
        } else {
            used += key
            val saved = canvas.save()
            canvas.resetMatrix()
            canvas.drawImage(copy.image, shown.left.toFloat(), shown.top.toFloat(), paint)
            canvas.restoreToCount(saved)
        }
        return copy != null
    }

    /** The pixels [to] is on, or null where the canvas is turned. */
    @Suppress("MagicNumber") // The matrix is a list of nine numbers, read by place.
    private fun Canvas.placeOf(to: Rect): Rect? {
        val m = localToDeviceAsMatrix33.mat
        val upright = m[1] == 0f && m[3] == 0f && m[0] > 0 && m[4] > 0 && m[6] == 0f && m[7] == 0f && m[8] == 1f
        if (!upright) return null
        return Rect.makeLTRB(to.left * m[0] + m[2], to.top * m[4] + m[5], to.right * m[0] + m[2], to.bottom * m[4] + m[5])
    }

    private fun copied(key: Key, sampling: SamplingMode): Copy? {
        val cut = key.cut
        val info = ImageInfo.makeN32(cut.right - cut.left, cut.bottom - cut.top, ColorAlphaType.PREMUL)
        val bitmap = Bitmap()
        if (!bitmap.allocPixels(info)) return null
        bitmap.erase(0)
        val canvas = Canvas(bitmap)
        val place = Rect.makeXYWH(key.left - cut.left, key.top - cut.top, key.width, key.height)
        canvas.drawImageRect(key.image, key.from, place, sampling, Paint().apply { isAntiAlias = true }, true)
        canvas.close()
        bitmap.setImmutable()
        return Copy(Image.makeFromBitmap(bitmap).also { bitmap.close() })
    }

    /** Whether [paint] does the same to a picture's copy, whose pixels are clear past the picture's edge. */
    private fun keeps(paint: Paint?): Boolean = paint == null ||
        (paint.imageFilter == null && paint.maskFilter == null && paint.shader == null && paint.blendMode in SAME)

    private fun near(value: Float) = (value * PARTS).let { if (abs(it) < MOST_PARTS) round(it) / PARTS else value }

    companion object {
        private const val WORTH = 0.2f

        /** The most kept: 4 bytes a pixel. */
        private const val MOST_PIXELS = 48_000_000L

        /** A place is the same to a part of a pixel no eye sees. */
        private const val PARTS = 256f
        private const val MOST_PARTS = 4e6f
        private val SAME =
            setOf(BlendMode.SRC_OVER, BlendMode.DST_OUT, BlendMode.PLUS, BlendMode.SRC_ATOP, BlendMode.SCREEN, BlendMode.MULTIPLY)
        private var current: ScreenCopies? = null

        /** Draws on [canvas] as [Canvas.drawPart] does where it is the preview's, or says no. */
        internal fun on(canvas: Canvas, draw: ScreenCopies.() -> Boolean): Boolean =
            current?.takeIf { it.canvas === canvas }?.draw() ?: false
    }
}

/** Draws [from] of [image] in [to], from the preview's copy of it at the screen's size where there is one ([ScreenCopies]). */
fun Canvas.drawPart(image: Image, from: Rect, to: Rect, sampling: SamplingMode, paint: Paint?) {
    if (!ScreenCopies.on(this) { draw(image, from, to, sampling, paint) }) drawImageRect(image, from, to, sampling, paint, true)
}
