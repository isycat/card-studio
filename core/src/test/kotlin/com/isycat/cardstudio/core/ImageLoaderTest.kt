package com.isycat.cardstudio.core

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ImageLoaderTest {
    private fun write(file: File, color: Color) {
        val image = BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB)
        image.setRGB(0, 0, color.rgb)
        ImageIO.write(image, "png", file)
    }

    @Test
    fun `reload picks up edits to the source file`() {
        val file = Files.createTempFile("card", ".png").toFile()
        write(file, Color.RED)
        val loaded = ImageLoader.load(file)
        write(file, Color.BLUE)

        val reloaded = ImageLoader.reload(loaded)

        assertEquals(Color.BLUE.rgb, reloaded.image.getRGB(0, 0))
    }

    @Test
    fun `pasted images reload to themselves`() {
        val pasted = LayerImage(ImageSource.Pasted(), BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB))
        assertSame(pasted, ImageLoader.reload(pasted))
    }

    @Test
    fun `webp is supported`() {
        assertTrue(ImageLoader.isSupported(File("card.webp")))
    }
}
