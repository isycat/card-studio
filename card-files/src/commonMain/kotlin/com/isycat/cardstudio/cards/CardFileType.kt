package com.isycat.cardstudio.cards

import com.isycat.editormodule.extension.FileDocumentType
import toolkit.files.FilePath
import toolkit.files.FileStore

/** A kind of card file (`.ptcgcard`): a document with an editor of its own, which can also be printed without opening it. */
interface CardFileType : FileDocumentType {
    /**
     * What [file], read from [files], prints: one card a face, always in the same order. Runs on any thread and can be
     * asked again. Throws IllegalArgumentException, saying why, where the file can't be read as a card.
     */
    suspend fun cards(files: FileStore, file: FilePath): List<Card>
}

/** A card, or one face of one, called [name]: a picture for each of the printer's layers it's on, bottom first. */
class Card(val name: String, val layers: List<CardLayer>)

/**
 * What a card prints on the layer [tag] names: "Color", "Overlay", "White", "Depth" or a name of the card's own. It's
 * [widthPx] by [heightPx] pixels at 44.494 pixels a millimetre, so a card of 63 x 88 mm is 2803 x 3915.
 */
interface CardLayer {
    val tag: String
    val widthPx: Int
    val heightPx: Int

    /**
     * The picture: rows from the top, each pixel four bytes, red, green, blue and alpha, the colours not multiplied by
     * the alpha. Drawn when asked, on any thread, and again each time.
     */
    suspend fun pixels(): ByteArray

    companion object {
        const val COLOR = "Color"
        const val OVERLAY = "Overlay"
        const val WHITE = "White"
        const val DEPTH = "Depth"
    }
}
