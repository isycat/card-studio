package com.isycat.cardstudio.core

import java.awt.image.BufferedImage
import java.io.File
import java.net.URI
import java.net.URLDecoder
import javax.imageio.ImageIO

/** Where a layer's image came from, so it can be reloaded after the source is edited. */
sealed interface ImageSource {
    val label: String

    data class FromFile(val file: File) : ImageSource {
        override val label: String get() = file.name
    }

    /** Downloaded from [url] (an image dropped or pasted from a web page); reloading downloads it again. */
    data class FromWeb(val url: String) : ImageSource {
        override val label: String
            get() {
                val name = url.substringBefore('#').substringBefore('?').trimEnd('/').substringAfterLast('/')
                val decoded = runCatching { URLDecoder.decode(name, Charsets.UTF_8) }.getOrDefault(name)
                return decoded.ifBlank { runCatching { URI(url).host }.getOrNull() ?: url }
            }
    }

    /** Pasted from the clipboard; there is nothing to reload from. */
    data class Pasted(override val label: String = "Pasted image") : ImageSource
}

/**
 * A layer's pixels and where they came from. [missing] marks a blank stand-in for a file that couldn't be read.
 * [stored] is a file holding exactly these pixels, which a project points at: the source file itself when the image was
 * read from one, or a copy saved beside the project. It's null for a pasted or web image until the project is saved,
 * and for an image that came in a card file, whose pixels may not match its source's any more.
 */
data class LayerImage(
    val source: ImageSource,
    val image: BufferedImage,
    val missing: Boolean = false,
    val stored: File? = (source as? ImageSource.FromFile)?.file,
) {
    val size: CardSize get() = CardSize(image.width, image.height)
    val canReload: Boolean get() = source !is ImageSource.Pasted
}

object ImageLoader {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 60_000

    // PNG, JPEG, BMP and GIF come with the JDK; WebP comes from TwelveMonkeys via ImageIO's service registry.
    val supportedExtensions: Set<String>
        get() = ImageIO.getReaderFileSuffixes().map { it.lowercase() }.toSet()

    fun isSupported(file: File): Boolean = file.extension.lowercase() in supportedExtensions

    fun load(file: File): LayerImage {
        val image = ImageIO.read(file) ?: throw IllegalArgumentException("${file.name} is not a readable image")
        return LayerImage(ImageSource.FromFile(file), image)
    }

    /** Downloads the image at [url] (http or https). Slow: call it off the UI thread. */
    fun download(url: String): LayerImage {
        val source = ImageSource.FromWeb(url)
        val connection =
            URI(url).toURL().openConnection().apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                // Some image hosts turn away requests that don't say what's asking.
                setRequestProperty("User-Agent", "cardSTUDIO")
            }
        val image =
            connection.getInputStream().use { ImageIO.read(it) }
                ?: throw IllegalArgumentException("${source.label} is not an image cardSTUDIO can read")
        return LayerImage(source, image)
    }

    /** A transparent stand-in for [file] at its last known size, kept so a missing file can be reloaded later. */
    fun missing(file: File, size: CardSize): LayerImage =
        LayerImage(ImageSource.FromFile(file), BufferedImage(size.widthPx, size.heightPx, BufferedImage.TYPE_INT_ARGB), missing = true)

    /** Reads [layer] again from its file or web address; pasted images are returned unchanged. */
    fun reload(layer: LayerImage): LayerImage = when (val source = layer.source) {
        is ImageSource.FromFile -> load(source.file)
        is ImageSource.FromWeb -> download(source.url)
        is ImageSource.Pasted -> layer
    }
}
