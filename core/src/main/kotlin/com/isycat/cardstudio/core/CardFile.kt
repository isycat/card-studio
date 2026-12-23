package com.isycat.cardstudio.core

import com.charleskorn.kaml.MultiLineStringStyle
import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.charleskorn.kaml.YamlMap
import com.charleskorn.kaml.YamlScalar
import kotlinx.serialization.Serializable
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.Base64
import javax.imageio.ImageIO

/**
 * One card on its own (`.cscard`), to move between projects and computers: YAML of these classes, holding each
 * layer's image as well as where it came from. [version] works like [ProjectFile.version].
 */
@Serializable
data class CardFile(
    val version: Int,
    /** The size the card is forced to print at, when it is. */
    val widthPx: Int? = null,
    val heightPx: Int? = null,
    val layers: List<CardLayerEntry> = emptyList(),
) {
    companion object {
        const val CURRENT_VERSION = 1
        const val EXTENSION = "cscard"

        /** What card files were called before 2026-10-23; they still open. */
        const val OLD_EXTENSION = "chcard"

        /** Every extension a card file opens from. */
        val EXTENSIONS = listOf(EXTENSION, OLD_EXTENSION)
    }
}

/**
 * One layer of a [CardFile]: its tag, where its image came from ([file], [url], or neither for a pasted image called
 * [name]), its [settings], and the image itself as base64 PNG, last so the rest reads first.
 */
@Serializable
data class CardLayerEntry(
    val tag: String,
    val tagSetByUser: Boolean = false,
    /** The full path of the file the image was read from. */
    val file: String? = null,
    /** The web address the image was downloaded from. */
    val url: String? = null,
    /** What a pasted image is called. */
    val name: String? = null,
    val widthPx: Int,
    val heightPx: Int,
    /** How the image is processed, where it differs from the project's settings for its tag; left out when it doesn't. */
    val settings: LayerSettings? = null,
    val png: String,
)

object CardCodec {
    private const val LINE_LENGTH = 76

    private val yaml =
        Yaml(
            configuration =
            YamlConfiguration(
                encodeDefaults = false,
                strictMode = false,
                // Base64 in lines under a literal block, so the file opens in any text editor.
                multiLineStringStyle = MultiLineStringStyle.Literal,
                // A full-size card image is tens of megabytes of base64, far over the YAML reader's default limit.
                codePointLimit = Int.MAX_VALUE,
            ),
        )

    fun encode(card: CardFile): String = yaml.encodeToString(CardFile.serializer(), card)

    fun decode(text: String): CardFile {
        val version = ((yaml.parseToYamlNode(text) as? YamlMap)?.get<YamlScalar>("version"))?.toInt()
        requireNotNull(version) { "Not a cardSTUDIO card: it has no version" }
        require(version <= CardFile.CURRENT_VERSION) {
            "This card was saved by a newer cardSTUDIO (format $version); update the app to open it"
        }
        return yaml.decodeFromString(CardFile.serializer(), text)
    }

    /** [image] as base64 PNG, wrapped in lines. */
    fun png(image: BufferedImage): String {
        val bytes = ByteArrayOutputStream().also { check(ImageIO.write(image, "png", it)) { "Couldn't write a PNG" } }.toByteArray()
        return Base64.getMimeEncoder(LINE_LENGTH, "\n".toByteArray()).encodeToString(bytes)
    }

    /** The image a [png] string holds. */
    fun image(png: String): BufferedImage = ImageIO.read(Base64.getMimeDecoder().decode(png).inputStream())
        ?: throw IllegalArgumentException("The card holds an unreadable image")
}
