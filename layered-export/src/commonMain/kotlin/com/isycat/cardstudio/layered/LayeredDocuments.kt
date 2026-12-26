package com.isycat.cardstudio.layered

import com.isycat.cardstudio.layered.afphoto.AffinityTemplate
import com.isycat.cardstudio.layered.afphoto.AfphotoWriter

/**
 * Layered picture files as bytes, on any platform: a Photoshop document (.psd) or an Affinity Photo document
 * (.afphoto) with one pixel layer per [PixelLayer], named as given.
 *
 * Layers are listed bottom first. Making one is slow for big pictures (seconds), so call it off the UI thread.
 */
object LayeredDocuments {
    /** The kinds of file these are, by extension. */
    val EXTENSIONS = listOf("psd", "afphoto")

    /** The document called [fileName], of the kind its extension says; an Affinity one names its [folder] too. */
    fun make(fileName: String, width: Int, height: Int, layers: List<PixelLayer>, folder: String = ""): ByteArray =
        when (fileName.substringAfterLast('.', "").lowercase()) {
            "psd" -> psd(width, height, layers)
            "afphoto" -> afphoto(fileName, width, height, layers, folder)
            else -> throw IllegalArgumentException("$fileName: layered files are .psd or .afphoto")
        }

    /** A Photoshop document (RGB, 8 bits) with a pixel layer for each of [layers], bottom first. */
    fun psd(width: Int, height: Int, layers: List<PixelLayer>): ByteArray = Psd.encode(width, height, layers)

    /**
     * An Affinity Photo 2 document (RGBA, 8 bits, sRGB) with a pixel layer for each of [layers], bottom first, naming
     * itself [fileName] in [folder] (none in the browser).
     */
    fun afphoto(fileName: String, width: Int, height: Int, layers: List<PixelLayer>, folder: String = ""): ByteArray {
        require(width > 0 && height > 0) { "The canvas needs at least one pixel" }
        val writer = AfphotoWriter(AffinityTemplate.bytes, width, height)
        layers.forEach(writer::add)
        return writer.write(fileName, folder)
    }
}
