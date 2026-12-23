package com.isycat.cardstudio.kit.ui

import com.isycat.cardstudio.kit.card.CardFiles
import com.isycat.cardstudio.kit.editor.CardDocument
import com.isycat.cardstudio.kit.editor.PictureStore
import com.isycat.cardstudio.kit.editor.PluginPrefs
import com.isycat.cardstudio.kit.pictures.PictureSources
import org.jetbrains.skia.Image
import java.io.File
import java.nio.file.Files

/** A [CardDocument] of plain-text cards with no pictures, its preferences in a new temporary folder. */
internal fun testDocument(): CardDocument<String> {
    val dir = Files.createTempDirectory("document").toFile()
    return CardDocument(PluginPrefs(File(dir, PluginPrefs.FILE_NAME)), NoPictures(), TextCards)
}

private object TextCards : PictureSources(), CardFiles<String> {
    override fun read(file: File) = file.readText()

    override fun write(card: String, file: File) = file.writeText(card)

    override fun withWholePaths(card: String, cardDir: File) = card

    override fun encode(card: String) = card

    override fun decode(text: String) = text
}

private class NoPictures : PictureStore<String>(TextCards) {
    override fun sources(card: String) = emptyList<String>()

    override fun rename(card: String, renames: Map<String, String>) = card

    override fun without(card: String, sources: Set<String>) = card

    override fun stored(src: String): Image? = null

    override fun forgetStored(source: String) = Unit
}
