package com.isycat.cardstudio.io

import com.isycat.cardstudio.Card
import com.isycat.cardstudio.core.CardFile
import com.isycat.cardstudio.core.ImageLoader
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import kotlinx.coroutines.CancellationException
import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.File
import java.net.URI
import java.net.URL

/** Images and cards pulled out of a paste, drop or file pick, plus anything that couldn't be read. */
data class Incoming(val images: List<LayerImage>, val failures: List<String>, val cards: List<Card> = emptyList()) {
    val isEmpty: Boolean get() = images.isEmpty() && cards.isEmpty() && failures.isEmpty()
}

/**
 * What a paste or drop holds, taken out of it straight away (a drop's data can be gone once the drop is over), apart
 * from the slow part: reading [files] and downloading [urls], which [load] does, off the UI thread.
 */
class Received(
    val files: List<File> = emptyList(),
    val images: List<LayerImage> = emptyList(),
    val urls: List<String> = emptyList(),
    val failures: List<String> = emptyList(),
) {
    val isSlow: Boolean get() = files.isNotEmpty() || urls.isNotEmpty()

    /** What there is without reading files or downloading: for a paste or drop that isn't [isSlow]. */
    fun now(): Incoming = Incoming(images, failures)

    /** Reads the files, the plugins' card files among them with [cardFiles], and downloads the addresses. Slow. */
    suspend fun load(cardFiles: CardFileReader = CardFileReader.NONE): Incoming {
        val fromFiles = Transfers.fromFiles(files, cardFiles)
        val downloads = urls.map { url -> url to runCatching { ImageLoader.download(url) } }
        return Incoming(
            images = images + fromFiles.images + downloads.mapNotNull { it.second.getOrNull() },
            failures =
            failures + fromFiles.failures +
                downloads.mapNotNull { (url, result) ->
                    result.exceptionOrNull()?.let { "${ImageSource.FromWeb(url).label}: ${it.message ?: "couldn't be downloaded"}" }
                },
            cards = fromFiles.cards,
        )
    }
}

/** Card files a plugin draws for the sheet, such as a card generator's `.ptcgcard`. */
interface CardFileReader {
    /** Whether [file] is one. */
    fun reads(file: File): Boolean

    /** The cards in [file], drawn: one, or one a face. Fails with the reason when it can't be read. */
    suspend fun read(file: File): List<Card>

    companion object {
        /** No plugin's: for where there are none. */
        val NONE = object : CardFileReader {
            override fun reads(file: File) = false

            override suspend fun read(file: File) = emptyList<Card>()
        }
    }
}

object Transfers {
    private val URL_FLAVOR = flavor("application/x-java-url;class=java.net.URL")
    private val URI_LIST_FLAVOR = flavor("text/uri-list;class=java.lang.String")
    private val HTML_FLAVOR = flavor("text/html;class=java.lang.String")
    private val IMG_SRC = Regex("""<img\b[^>]*?\bsrc\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    fun fromClipboard(): Received = read(Toolkit.getDefaultToolkit().systemClipboard.getContents(null))

    /**
     * Files keep their path so they can be reloaded. Image data becomes a pasted layer, or a web one when it came with
     * its address (an image copied in a browser). A bare image address, dropped or pasted, is downloaded.
     */
    fun read(transferable: Transferable?): Received = when {
        transferable == null -> Received()

        transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) -> {
            @Suppress("UNCHECKED_CAST")
            Received(files = transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File>)
        }

        transferable.isDataFlavorSupported(DataFlavor.imageFlavor) -> {
            val image = (transferable.getTransferData(DataFlavor.imageFlavor) as Image).toBufferedImage()
            val source = addresses(transferable).firstOrNull { it.isWeb }?.let(ImageSource::FromWeb) ?: ImageSource.Pasted()
            Received(images = listOf(LayerImage(source, image)))
        }

        else -> {
            val (web, local) = addresses(transferable).partition { it.isWeb }
            val files = local.mapNotNull { runCatching { File(URI(it)) }.getOrNull() }
            if (web.isEmpty() && files.isEmpty()) {
                Received(failures = listOf("There's no image, image file or image address to add"))
            } else {
                Received(files = files, urls = web)
            }
        }
    }

    /**
     * Reads image files, the cards in `.cscard` (or older `.chcard`) files, and the card files a plugin draws
     * ([cardFiles]); folders add what's in them, in name order.
     */
    suspend fun fromFiles(files: List<File>, cardFiles: CardFileReader = CardFileReader.NONE): Incoming {
        val expanded = files.flatMap { if (it.isDirectory) it.listFiles()?.sortedBy { f -> f.name }.orEmpty() else listOf(it) }
        val images = mutableListOf<LayerImage>()
        val cards = mutableListOf<Card>()
        val failures = mutableListOf<String>()
        expanded.filter { it.isFile }.forEach { file ->
            when {
                file.extension.lowercase() in CardFile.EXTENSIONS ->
                    runCatching { CardIo.read(file) }
                        .onSuccess { cards += it }
                        .onFailure { failures += "${file.name}: ${it.message}" }

                cardFiles.reads(file) ->
                    try {
                        cards += cardFiles.read(file)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (@Suppress("TooGenericExceptionCaught") failed: Exception) {
                        // A plugin's drawing can fail as reading a file or a picture can.
                        failures += "${file.name}: ${failed.message ?: failed::class.simpleName}"
                    }

                ImageLoader.isSupported(file) ->
                    runCatching { ImageLoader.load(file) }
                        .onSuccess { images += it }
                        .onFailure { failures += "${file.name}: ${it.message}" }

                else -> failures += "${file.name}: not a supported image or card"
            }
        }
        return Incoming(images, failures, cards)
    }

    /**
     * The addresses [transferable] points at. An `<img>` in copied or dragged HTML is the image itself, and wins over
     * the rest: a dragged link's address may be the page around the image.
     */
    private fun addresses(transferable: Transferable): List<String> {
        fun text(flavor: DataFlavor?): String? = flavor?.takeIf(transferable::isDataFlavorSupported)?.let {
            runCatching { transferable.getTransferData(it) }.getOrNull()
        }?.toString()

        val fromHtml = text(HTML_FLAVOR)?.let { html -> IMG_SRC.find(html)?.groupValues?.get(1)?.replace("&amp;", "&") }
        val fromUrl = URL_FLAVOR?.takeIf(transferable::isDataFlavorSupported)?.let {
            (runCatching { transferable.getTransferData(it) }.getOrNull() as? URL)?.toString()
        }
        val fromList = text(URI_LIST_FLAVOR)?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() && !it.startsWith("#") }.orEmpty()
        val fromText = text(DataFlavor.stringFlavor)?.trim()?.takeIf { it.isWeb && it.none(Char::isWhitespace) }
        val all = fromHtml?.let(::listOf) ?: (listOfNotNull(fromUrl) + fromList + listOfNotNull(fromText))
        return all.filter { it.isWeb || it.startsWith("file:", ignoreCase = true) }.distinct()
    }

    private val String.isWeb: Boolean get() = startsWith("http://", ignoreCase = true) || startsWith("https://", ignoreCase = true)

    private fun flavor(mime: String): DataFlavor? = runCatching { DataFlavor(mime) }.getOrNull()

    private fun Image.toBufferedImage(): BufferedImage {
        if (this is BufferedImage) return this
        val copy = BufferedImage(getWidth(null), getHeight(null), BufferedImage.TYPE_INT_ARGB)
        copy.createGraphics().apply {
            drawImage(this@toBufferedImage, 0, 0, null)
            dispose()
        }
        return copy
    }
}
