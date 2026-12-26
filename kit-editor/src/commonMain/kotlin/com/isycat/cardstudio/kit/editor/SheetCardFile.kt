package com.isycat.cardstudio.kit.editor

import com.charleskorn.kaml.MultiLineStringStyle
import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.isycat.cardstudio.cards.Card
import com.isycat.cardstudio.cards.CardLayer
import com.isycat.cardstudio.kit.pictures.pictureOf
import kotlinx.serialization.Serializable
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.ImageInfo
import kotlin.io.encoding.Base64

/**
 * A card as a `.cscard` file, which holds its printed layers alone: YAML with each layer's tag, where it came from and its
 * image as base64 PNG. The layers come from the card's own file, or without one are pictures called the card's name.
 */
object SheetCardFile {
    /** [card] as the file's text; [source] is the path of the card's own file, where it has one. */
    suspend fun encode(card: Card, source: String?): String = yaml.encodeToString(
        FileCard.serializer(),
        FileCard(
            version = VERSION,
            layers = card.layers.map { layer ->
                Layer(
                    tag = layer.tag.trim(),
                    tagSetByUser = true,
                    file = source,
                    name = card.name.takeIf { source == null },
                    widthPx = layer.widthPx,
                    heightPx = layer.heightPx,
                    png = png(layer),
                )
            },
        ),
    )

    /** [layer]'s picture as base64 PNG, in lines of 76 characters. */
    private suspend fun png(layer: CardLayer): String {
        val picture = pictureOf(ImageInfo(layer.widthPx, layer.heightPx, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL), layer.pixels())
        val bytes = try {
            checkNotNull(picture.encodeToData(EncodedImageFormat.PNG)) { "Couldn't write a PNG" }.bytes
        } finally {
            picture.close()
        }
        return Base64.encode(bytes).chunked(LINE_LENGTH).joinToString("\n")
    }

    // The desktop's own settings for card files (cardSTUDIO's core CardCodec).
    private val yaml = Yaml(
        configuration = YamlConfiguration(
            encodeDefaults = false,
            strictMode = false,
            multiLineStringStyle = MultiLineStringStyle.Literal,
            codePointLimit = Int.MAX_VALUE,
        ),
    )

    private const val VERSION = 1
    private const val LINE_LENGTH = 76

    /** The file: its format's [version] and its layers. A card editor's cards are never forced to a size. */
    @Serializable
    private class FileCard(val version: Int, val widthPx: Int? = null, val heightPx: Int? = null, val layers: List<Layer> = emptyList())

    /** One layer: its tag, where its image came from ([file], [url], or a picture called [name]), its size and pixels. */
    @Serializable
    private class Layer(
        val tag: String,
        val tagSetByUser: Boolean = false,
        val file: String? = null,
        val url: String? = null,
        val name: String? = null,
        val widthPx: Int,
        val heightPx: Int,
        val png: String,
    )
}
