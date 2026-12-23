package com.isycat.cardstudio.startup

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** launching "should open instantly and if not, it shouldn't ever just be nothingness". */
class SplashArtTest {
    @Test
    fun `the splash is the theme's surface with the name on it`() {
        val image = SplashArt.image(Startup.FIRST_STEP)
        assertEquals(SplashArt.WIDTH to SplashArt.HEIGHT, image.width to image.height)
        assertEquals(SURFACE, image.getRGB(SplashArt.WIDTH / 2, 4) and RGB)
        // Something (the icon and the name) is drawn across the middle.
        val middle = SplashArt.statusStrip.y / 2
        assertTrue((0 until SplashArt.WIDTH).count { image.getRGB(it, middle) and RGB != SURFACE } > SplashArt.WIDTH / 10)
    }

    /**
     * the splash "is missing corner rounding". Its corners are transparent outside the round
     * outline, also after the status is drawn over it, as at startup.
     */
    @Test
    fun `the splash's corners are round and transparent, the status drawn inside them`() {
        val image = SplashArt.image(Startup.FIRST_STEP)
        val g = image.createGraphics()
        SplashArt.paintStatus(g, "Loading plugins… a long status line that runs to the edge of the strip", progress = 1f)
        g.dispose()
        val corners = listOf(0 to 0, SplashArt.WIDTH - 1 to 0, 0 to SplashArt.HEIGHT - 1, SplashArt.WIDTH - 1 to SplashArt.HEIGHT - 1)
        corners.forEach { (x, y) -> assertEquals(0, image.getRGB(x, y) ushr ALPHA_SHIFT, "corner $x,$y is transparent") }
        assertEquals(OPAQUE, image.getRGB(SplashArt.WIDTH / 2, 0) ushr ALPHA_SHIFT, "the top edge is opaque")
        assertEquals(OPAQUE, image.getRGB(0, SplashArt.HEIGHT / 2) ushr ALPHA_SHIFT, "the left edge is opaque")
    }

    @Test
    fun `saying what's happening redraws only the status strip, with the bar filled as far as it's got`() {
        val image = SplashArt.image(Startup.FIRST_STEP)
        val before = image.pixels()
        val g = image.createGraphics()
        SplashArt.paintStatus(g, "Opening the window…", progress = 0.6f)
        g.dispose()
        val after = image.pixels()
        val strip = SplashArt.statusStrip
        val changed = before.indices.filter { before[it] != after[it] }.map { it / SplashArt.WIDTH }
        assertTrue(changed.isNotEmpty())
        assertTrue(changed.all { it >= strip.y }, "only rows from ${strip.y} change")
        // Filled at a third of the way across, not at the far end.
        val barY = (strip.y until strip.y + strip.height).first { y -> image.getRGB(SplashArt.WIDTH / 3, y) and RGB == ACCENT }
        assertNotEquals(ACCENT, image.getRGB(SplashArt.WIDTH - 40, barY) and RGB)
        System.getProperty("cardstudio.splashPreview")?.let { ImageIO.write(image, "png", File(it)) }
    }

    private fun BufferedImage.pixels() = getRGB(0, 0, width, height, null, 0, width)

    private companion object {
        const val RGB = 0xFFFFFF
        const val SURFACE = 0x1A1624
        const val ACCENT = 0xC9B1F1
        const val ALPHA_SHIFT = 24
        const val OPAQUE = 0xFF
    }
}
