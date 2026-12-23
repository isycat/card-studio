package com.isycat.cardstudio.kit.pictures

import com.isycat.cardstudio.kit.platform.locked
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import kotlin.math.sqrt

/**
 * Large pictures' copies at half their size, half that and so on, for drawing them small: the graphics card is then given
 * a picture of about the size it's drawn at, where a frame layer at four times the size takes 50 MB of its memory and
 * tens of milliseconds to upload. Each copy's pixels are averages of the picture's, so it's drawn smoother than
 * the whole picture is without mipmaps. Only the browser's decoder makes them; elsewhere a picture is drawn from its own
 * pixels.
 */
object ReducedPictures {
    private val copies = HashMap<Image, List<Image>>()

    /** Keeps [reduced], each half the size of the one before and the first half of [image]'s, until [forget]. */
    fun keep(image: Image, reduced: List<Image>) = locked(this) {
        if (reduced.isNotEmpty()) copies[image] = reduced
    }

    fun forget(image: Image) = locked(this) { copies.remove(image) }

    /** The smallest of [image] and its copies with at least [width] pixels across, or [image] itself. */
    fun of(image: Image, width: Float): Image = locked(this) { copies[image] }?.lastOrNull { it.width >= width } ?: image
}

/** Draws the whole of [image] in [to], from its copy nearest the size it's drawn at ([ReducedPictures]). */
fun Canvas.drawWhole(image: Image, to: Rect, sampling: SamplingMode, paint: Paint?) {
    val m = localToDeviceAsMatrix33.mat
    val across = to.width * sqrt(m[0] * m[0] + m[3] * m[3])
    val drawn = ReducedPictures.of(image, across)
    drawImageRect(drawn, Rect.makeWH(drawn.width.toFloat(), drawn.height.toFloat()), to, sampling, paint, true)
}
