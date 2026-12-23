package com.isycat.cardstudio

import com.isycat.cardstudio.core.ImageLoader
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.LayerTag
import com.isycat.cardstudio.io.CardIo
import com.isycat.cardstudio.io.Received
import com.isycat.cardstudio.io.Transfers
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

class TransfersTest {
    private fun transferable(flavor: DataFlavor, data: Any) = object : Transferable {
        override fun getTransferDataFlavors() = arrayOf(flavor)

        override fun isDataFlavorSupported(f: DataFlavor) = f == flavor

        override fun getTransferData(f: DataFlavor) = data
    }

    @Test
    fun `dropped files keep their source for reloading and skip non images`() {
        val dir = Files.createTempDirectory("drop").toFile()
        val png = File(dir, "card.png").also { ImageIO.write(BufferedImage(3, 3, BufferedImage.TYPE_INT_RGB), "png", it) }
        val txt = File(dir, "notes.txt").also { it.writeText("hi") }

        val incoming = Transfers.read(transferable(DataFlavor.javaFileListFlavor, listOf(png, txt))).loaded()

        assertEquals(ImageSource.FromFile(png), incoming.images.single().source)
        assertEquals(listOf("notes.txt: not a supported image or card"), incoming.failures)
    }

    @Test
    fun `dropped folders add their images in name order`() {
        val dir = Files.createTempDirectory("folder").toFile()
        listOf("b.png", "a.png").forEach { ImageIO.write(BufferedImage(3, 3, BufferedImage.TYPE_INT_RGB), "png", File(dir, it)) }

        val incoming = runBlocking { Transfers.fromFiles(listOf(dir)) }

        assertEquals(listOf("a.png", "b.png"), incoming.images.map { it.source.label })
    }

    @Test
    fun `pasted image data becomes a pasted layer`() {
        val incoming = Transfers.read(transferable(DataFlavor.imageFlavor, BufferedImage(5, 7, BufferedImage.TYPE_INT_ARGB))).loaded()
        assertIs<ImageSource.Pasted>(incoming.images.single().source)
        assertEquals(7, incoming.images.single().image.height)
    }

    private fun transferable(vararg data: Pair<DataFlavor, Any>) = object : Transferable {
        override fun getTransferDataFlavors() = data.map { it.first }.toTypedArray()

        override fun isDataFlavorSupported(f: DataFlavor) = data.any { it.first == f }

        override fun getTransferData(f: DataFlavor) = data.first { it.first == f }.second
    }

    @Test
    fun `dropped card files add their cards`() {
        val dir = Files.createTempDirectory("cards").toFile()
        val image = LayerImage(ImageSource.Pasted(), BufferedImage(3, 3, BufferedImage.TYPE_INT_ARGB))
        val file = File(dir, "absol.cscard").also { CardIo.write(Card(1, listOf(CardLayer(image, LayerTag.WHITE))), it) }

        val incoming = Transfers.read(transferable(DataFlavor.javaFileListFlavor, listOf(file))).loaded()

        assertEquals(emptyList(), incoming.failures)
        assertEquals(listOf(LayerTag.WHITE), incoming.cards.single().layers.map { it.tag })
    }

    /** Card files are .cscard since 2026-10-23 (isycat); the ones saved before as .chcard keep opening. */
    @Test
    fun `card files saved as chcard, before the rename, still open`() {
        val dir = Files.createTempDirectory("cards").toFile()
        val image = LayerImage(ImageSource.Pasted(), BufferedImage(3, 3, BufferedImage.TYPE_INT_ARGB))
        val file = File(dir, "Absol.CHCARD").also { CardIo.write(Card(1, listOf(CardLayer(image, LayerTag.COLOR))), it) }

        val incoming = runBlocking { Transfers.fromFiles(listOf(file)) }

        assertEquals(emptyList(), incoming.failures)
        assertEquals(listOf(LayerTag.COLOR), incoming.cards.single().layers.map { it.tag })
    }

    @Test
    fun `an image copied in a browser keeps its web address`() {
        val html = DataFlavor("text/html;class=java.lang.String")
        val copied =
            transferable(
                DataFlavor.imageFlavor to BufferedImage(5, 7, BufferedImage.TYPE_INT_ARGB),
                html to "<meta charset='utf-8'><img src=\"https://example.com/a.png?x=1&amp;y=2\" alt=\"\">",
            )

        val received = Transfers.read(copied)

        assertFalse(received.isSlow, "the image came with it, so there's nothing to download")
        assertEquals(ImageSource.FromWeb("https://example.com/a.png?x=1&y=2"), received.loaded().images.single().source)
    }

    @Test
    fun `a dropped or pasted image address is downloaded, and reloads from it`() {
        var color = 0xFF0000FF.toInt()
        val server =
            HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                createContext("/art/card.png") { exchange ->
                    val bytes = ByteArrayOutputStream().also {
                        ImageIO.write(BufferedImage(4, 6, BufferedImage.TYPE_INT_ARGB).apply { setRGB(0, 0, color) }, "png", it)
                    }.toByteArray()
                    exchange.sendResponseHeaders(200, bytes.size.toLong())
                    exchange.responseBody.use { it.write(bytes) }
                }
                start()
            }
        try {
            val url = "http://127.0.0.1:${server.address.port}/art/card.png"
            val received = Transfers.read(transferable(DataFlavor.stringFlavor to "  $url\n"))
            assertEquals(listOf(url), received.urls)

            val image = received.loaded().images.single()
            assertEquals(ImageSource.FromWeb(url), image.source)
            assertEquals("card.png", image.source.label)
            assertEquals(color, image.image.getRGB(0, 0))

            color = 0xFF00FF00.toInt()
            assertEquals(color, ImageLoader.reload(image).image.getRGB(0, 0))

            val missing = Transfers.read(transferable(DataFlavor.stringFlavor to url.replace("card", "nothing"))).loaded()
            assertEquals(1, missing.failures.size)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `text that isn't an address adds nothing`() {
        val incoming = Transfers.read(transferable(DataFlavor.stringFlavor to "hello there")).loaded()
        assertEquals(listOf("There's no image, image file or image address to add"), incoming.failures)
    }

    private fun Received.loaded() = runBlocking { load() }
}
