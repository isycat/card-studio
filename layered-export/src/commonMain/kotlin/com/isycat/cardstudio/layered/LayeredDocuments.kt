package com.isycat.cardstudio.layered

import com.isycat.cardstudio.layered.afphoto.AfphotoWriter

/**
 * Layered picture files as bytes, on any platform: a Photoshop document (.psd) or an Affinity Photo document
 * (.afphoto) with one pixel layer per [PixelLayer], named as given. On the desktop, LayeredFiles writes them to disk.
 *
 * Layers are listed bottom first. Making one is slow for big pictures (seconds), so call it off the UI thread.
 */
object LayeredDocuments {
    /** The kinds of file these are, by extension. */
    val EXTENSIONS = listOf("psd", "afphoto")

    /** A Photoshop document (RGB, 8 bits) with a pixel layer for each of [layers], bottom first. */
    fun psd(width: Int, height: Int, layers: List<PixelLayer>): ByteArray = Psd.encode(width, height, layers)

    /**
     * An Affinity Photo 2 document (RGBA, 8 bits, sRGB) with a pixel layer for each of [layers], bottom first, made from
     * the Affinity-saved [template], and naming itself [fileName] in [folder] (none in the browser). The browser reads only
     * templates whose document is stored uncompressed, as the web app's copy is.
     */
    fun afphoto(template: ByteArray, fileName: String, width: Int, height: Int, layers: List<PixelLayer>, folder: String = ""): ByteArray {
        require(width > 0 && height > 0) { "The canvas needs at least one pixel" }
        val writer = AfphotoWriter(template, width, height)
        layers.forEach(writer::add)
        return writer.write(fileName, folder)
    }
}
