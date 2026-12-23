package com.isycat.cardstudio.kit.pictures

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/**
 * A picture file whose pixels were written premultiplied, read back as they are: no conversion either way, which could
 * round a pixel differently on another platform. Null when the bytes aren't a picture.
 */
fun storedPixelsOf(bytes: ByteArray): Image? = runCatching {
    val codec = Codec.makeFromData(Data.makeFromBytes(bytes))
    val bitmap = Bitmap()
    bitmap.allocPixels(ImageInfo(codec.imageInfo.width, codec.imageInfo.height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL))
    codec.readPixels(bitmap)
    bitmap.setAlphaType(ColorAlphaType.PREMUL)
    bitmap.setImmutable()
    Image.makeFromBitmap(bitmap)
}.getOrNull()

/**
 * Decodes [file] into the same pixels as [rasterOf] (or [storedPixelsOf] when [stored]) and hands the picture to
 * [done], null when it isn't a picture.
 *
 * On the desktop it decodes on the calling thread, which should be a background one. In the browser the one thread
 * also runs the UI, so a PNG or lossless WebP is decoded by the browser on a worker thread, and [done] is called later
 * on the UI thread. That's used only after a check, at the first picture, that the browser's pixels match Skia's
 * exactly; any other picture, and every picture where the check fails, is decoded by Skia at once.
 */
expect fun decodePicture(file: PictureFile, stored: Boolean = false, done: (Image?) -> Unit)

/** [decodePicture] for a file's [bytes]. */
fun decodePicture(bytes: ByteArray, stored: Boolean = false, done: (Image?) -> Unit) = decodePicture(PictureFile(bytes), stored, done)

/**
 * A picture of [pixels], which are as [info] says, row by row with no padding. In the browser they go into Skia in one
 * copy, where Image.makeRaster makes a call for every byte.
 */
expect suspend fun pictureOf(info: ImageInfo, pixels: ByteArray): Image

/**
 * [image]'s pixels in the [width] × [height] box at ([left], [top]), as [info]'s colour and alpha types have them (its
 * size is the box's), row by row with no padding; null when they can't be read. Only that box is read: in the browser
 * every byte read out of Skia is a call of its own, so reading a whole large picture to look at part of it takes
 * seconds, and copying the whole picture first (Bitmap.makeFromImage) costs its full size again.
 */
fun pixelsOf(image: Image, left: Int, top: Int, info: ImageInfo): ByteArray? {
    val bitmap = Bitmap()
    try {
        if (!bitmap.allocPixels(info) || !image.readPixels(bitmap, left, top)) return null
        return bitmap.readPixels(info, info.minRowBytes, 0, 0)
    } finally {
        bitmap.close()
    }
}

/** The alpha of [image]'s pixels in the [width] × [height] box at ([left], [top]), one byte a pixel ([pixelsOf]). */
fun alphaOf(image: Image, left: Int, top: Int, width: Int, height: Int): ByteArray? =
    pixelsOf(image, left, top, ImageInfo.makeA8(width, height))
