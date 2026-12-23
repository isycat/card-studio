package com.isycat.cardstudio.io

import com.isycat.cardstudio.Card
import com.isycat.cardstudio.CardLayer
import com.isycat.cardstudio.core.CardCodec
import com.isycat.cardstudio.core.CardFile
import com.isycat.cardstudio.core.CardLayerEntry
import com.isycat.cardstudio.core.CardSize
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.LayerSettings
import com.isycat.cardstudio.core.LayerTag
import java.io.File

/**
 * Reads and writes `.cscard` files: one card with its tagged layers, each with its image inside and where it came
 * from, so the card opens on any computer, and reloads from its sources where they're there.
 */
object CardIo {
    fun write(card: Card, file: File) {
        val missing = card.layers.filter { it.image.missing }
        require(missing.isEmpty()) { "${missing.joinToString { it.image.source.label }} is missing; reload or remove it first" }
        val entry =
            CardFile(
                version = CardFile.CURRENT_VERSION,
                widthPx = card.forcedSize?.widthPx,
                heightPx = card.forcedSize?.heightPx,
                layers =
                card.layers.map { layer ->
                    val source = layer.image.source
                    CardLayerEntry(
                        tag = layer.tag.name,
                        tagSetByUser = layer.tagSetByUser,
                        file = (source as? ImageSource.FromFile)?.file?.absolutePath,
                        url = (source as? ImageSource.FromWeb)?.url,
                        name = (source as? ImageSource.Pasted)?.label,
                        widthPx = layer.size.widthPx,
                        heightPx = layer.size.heightPx,
                        settings = layer.settings.orNull(),
                        png = CardCodec.png(layer.image.image),
                    )
                },
            )
        ProjectIo.writeAtomically(file, CardCodec.encode(entry))
    }

    /**
     * The card in [file], to add with [com.isycat.cardstudio.AppState.importCards], which gives it an id and matches
     * its tags to the project's by name. Its images are the ones the card holds, not re-read from their sources.
     */
    fun read(file: File): Card {
        val entry = CardCodec.decode(file.readText())
        val layers =
            entry.layers.map { layer ->
                val source =
                    layer.url?.let(ImageSource::FromWeb)
                        ?: layer.file?.let { ImageSource.FromFile(File(it)) }
                        ?: ImageSource.Pasted(layer.name ?: "Pasted image")
                // Not stored anywhere yet: a project saves a copy, as the source may not hold these pixels.
                CardLayer(
                    LayerImage(source, CardCodec.image(layer.png), stored = null),
                    LayerTag(layer.tag.trim()),
                    layer.tagSetByUser,
                    layer.settings ?: LayerSettings.NONE,
                )
            }
        val forced = entry.widthPx?.let { width -> entry.heightPx?.let { CardSize(width, it) } }
        return Card(0, layers, forced)
    }

    /** A name for [card]'s file, without the extension: its first image's, e.g. `Mega Absol` for `Mega Absol.png`. */
    fun nameFor(card: Card): String {
        val label = card.layers.firstOrNull()?.image?.source?.label ?: "Card"
        return fileSafe(label.substringBeforeLast('.'), "Card")
    }
}
