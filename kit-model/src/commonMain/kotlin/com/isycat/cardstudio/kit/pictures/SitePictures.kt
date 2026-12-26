package com.isycat.cardstudio.kit.pictures

/**
 * The picture at [path] in the asset pack called [pack], from where the web app's packs are, tried until they can be
 * reached; null when the pack has no such picture, and on a computer, which has its packs in folders.
 */
expect suspend fun sitePicture(pack: String, path: String): PictureFile?
