package com.isycat.cardstudio.kit.editor

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import com.isycat.cardstudio.cards.CardLayer
import com.isycat.cardstudio.kit.platform.ioDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo

/**
 * One printed layer of a card, drawn [width] by [height] pixels by [draw] on [thread] (the scene thread) each time it's
 * asked for. A card printed on its side is turned upright, so it takes a card's slot on a sheet like any other card.
 */
class DrawnLayer(
    override val tag: String,
    private val width: Int,
    private val height: Int,
    private val thread: CoroutineDispatcher,
    private val draw: () -> ImageBitmap,
) : CardLayer {
    private val sideways = width > height
    override val widthPx = if (sideways) height else width
    override val heightPx = if (sideways) width else height

    override suspend fun pixels(): ByteArray {
        val drawn = withContext(thread) {
            val picture = draw().asSkiaBitmap()
            try {
                val straight = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
                checkNotNull(picture.readPixels(straight, width * BYTES, 0, 0)) { "The card's picture couldn't be read" }
            } finally {
                picture.close()
            }
        }
        return if (sideways) withContext(ioDispatcher) { upright(drawn, width, height) } else drawn
    }
}

/** The picture [pixels], [width] by [height], turned a quarter clockwise: every pixel moved, none blended. */
internal fun upright(pixels: ByteArray, width: Int, height: Int): ByteArray {
    // The pixel at (x, y) goes to (height - 1 - y, x) of the turned picture, which is [height] pixels wide.
    val turned = ByteArray(pixels.size)
    for (y in 0 until height) {
        for (x in 0 until width) {
            val from = (y * width + x) * BYTES
            pixels.copyInto(turned, (x * height + (height - 1 - y)) * BYTES, from, from + BYTES)
        }
    }
    return turned
}

private const val BYTES = 4
