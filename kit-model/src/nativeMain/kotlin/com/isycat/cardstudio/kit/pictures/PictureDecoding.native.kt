package com.isycat.cardstudio.kit.pictures

import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

actual fun decodePicture(file: PictureFile, stored: Boolean, done: (Image?) -> Unit) {
    done(if (stored) storedPixelsOf(file.bytes) else rasterOf(file.bytes))
}

actual suspend fun pictureOf(info: ImageInfo, pixels: ByteArray): Image = Image.makeRaster(info, pixels, info.minRowBytes)
