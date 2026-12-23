package com.isycat.cardstudio.kit.pictures

/**
 * A picture file as it was read or fetched, to decode ([decodePicture]). In the browser a fetched one stays where the
 * browser put it and goes to the decoding worker as it is: copying megabytes into the app and out again holds up the UI.
 */
expect class PictureFile(bytes: ByteArray) {
    /** The file's bytes. In the browser, copied into the app when they're asked for. */
    val bytes: ByteArray
}
