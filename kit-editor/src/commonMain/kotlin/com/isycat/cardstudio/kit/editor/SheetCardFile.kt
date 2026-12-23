package com.isycat.cardstudio.kit.editor

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import com.charleskorn.kaml.MultiLineStringStyle
import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.isycat.cardstudio.generator.GeneratorCard
import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.cardstudio.kit.io.writeText
import kotlinx.serialization.Serializable
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import kotlin.io.encoding.Base64

/**
 * A card as a `.cscard` file, the file cardSTUDIO's sheet opens, for a shell without the desktop app's own writer (the
 * web app): YAML with each layer's tag, where it came from and its image as base64 PNG, every field as the desktop
 * writes a card a generator sends it. A layer's [com.isycat.cardstudio.generator.GeneratorLayer.source] is a web
 * address or a file's path; a layer without one is a picture called the card's name.
 */
object SheetCardFile {
    fun write(file: LocalFile, card: GeneratorCard) = file.writeText(encode(card))

    fun encode(card: GeneratorCard): String = yaml.encodeToString(
        Card.serializer(),
        Card(
            version = VERSION,
            layers = card.layers.map { layer ->
                val from = layer.source?.trim()?.takeIf { it.isNotEmpty() }
                val web = from != null && WEB.any { from.startsWith(it, ignoreCase = true) }
                Layer(
                    tag = layer.tag.trim(),
                    tagSetByUser = true,
                    file = from?.takeUnless { web },
                    url = from?.takeIf { web },
                    name = card.name.takeIf { from == null },
                    widthPx = layer.image.width,
                    heightPx = layer.image.height,
                    png = png(layer.image),
                )
            },
        ),
    )

    /** [image] as base64 PNG, in lines of 76 characters. */
    private fun png(image: ImageBitmap): String {
        val picture = Image.makeFromBitmap(image.asSkiaBitmap())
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
    private val WEB = listOf("http://", "https://")

    /** The file: its format's [version] and its layers. A generator's cards are never forced to a size. */
    @Serializable
    private class Card(val version: Int, val widthPx: Int? = null, val heightPx: Int? = null, val layers: List<Layer> = emptyList())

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
