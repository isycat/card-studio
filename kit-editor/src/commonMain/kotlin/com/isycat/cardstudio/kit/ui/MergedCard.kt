package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Image
import org.jetbrains.skia.Picture
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import kotlin.math.ceil

/**
 * [look]'s card as one picture at its full size, with others at half of that and so on. A card has many pictures as large
 * as itself, and scaling one takes most of the time that drawing it takes: from here one is scaled in place of all.
 */
internal class MergedCard private constructor(val look: CardLook, private val pictures: List<Image>) {
    /** Draws the card at its own size from the smallest picture that has the pixels for [scale]. */
    fun draw(scope: DrawScope, scale: Float) = with(scope) {
        val size = look.scene.size
        val picture = pictures.lastOrNull { it.width >= size.width * scale } ?: pictures.first()
        val all = Rect.makeWH(picture.width.toFloat(), picture.height.toFloat())
        drawContext.canvas.nativeCanvas.drawImageRect(picture, all, Rect.makeWH(size.width, size.height), SamplingMode.LINEAR, null, true)
    }

    fun close() = pictures.forEach { it.close() }

    companion object {
        /** The most pixels of the largest picture: 4 bytes each. */
        private const val MOST_PIXELS = 13_000_000f
        private const val LEAST_WIDE = 400

        /** The size [card] is merged at, where [full] pixels a unit is its full size. */
        fun scaleOf(card: Size, full: Float) = minOf(full, kotlin.math.sqrt(MOST_PIXELS / (card.width * card.height)))

        /** [drawn] is [look]'s card at [scale]. Null once it is not [needed] any more. */
        suspend fun of(look: CardLook, drawn: Picture, scale: Float, needed: () -> Boolean): MergedCard? {
            val size = IntSize(ceil(look.scene.size.width * scale).toInt(), ceil(look.scene.size.height * scale).toInt())
            val pictures = ArrayList<Image>()
            var next = painted(size, needed) { it.drawPicture(drawn) }
            while (next != null) {
                val from: Image = next
                pictures += from
                if (from.width / 2 < LEAST_WIDE) return MergedCard(look, pictures)
                // Each pixel is the average of four.
                val half = Rect.makeWH(from.width / 2f, from.height / 2f)
                val all = Rect.makeWH(from.width.toFloat(), from.height.toFloat())
                next = painted(IntSize(from.width / 2, from.height / 2), needed) {
                    it.drawImageRect(from, all, half, SamplingMode.LINEAR, null, true)
                }
            }
            pictures.forEach { it.close() }
            return null
        }

        /** A picture of [size] pixels, painted by [draw] a part at a time on several threads. */
        private suspend fun painted(size: IntSize, needed: () -> Boolean, draw: (Canvas) -> Unit): Image? {
            val bitmap = Bitmap()
            if (!bitmap.allocN32Pixels(size.width, size.height)) return null
            bitmap.erase(0)
            val cells = cellsOf(IntRect(0, 0, size.width, size.height))
            val left = Channel<Int>(cells.size)
            cells.indices.forEach { left.trySend(it) }
            left.close()
            coroutineScope {
                repeat(minOf(THREADS, cells.size)) {
                    launch(Dispatchers.Default) {
                        val canvas = Canvas(bitmap)
                        for (index in left) {
                            if (!needed()) break
                            val cell = cells[index]
                            val saved = canvas.save()
                            canvas.clipRect(
                                Rect.makeXYWH((cell.x * TILE).toFloat(), (cell.y * TILE).toFloat(), TILE.toFloat(), TILE.toFloat()),
                            )
                            draw(canvas)
                            canvas.restoreToCount(saved)
                        }
                        canvas.close()
                    }
                }
            }
            if (!needed()) return null.also { bitmap.close() }
            bitmap.setImmutable()
            return Image.makeFromBitmap(bitmap).also { bitmap.close() }
        }

        private const val THREADS = 4
    }
}
