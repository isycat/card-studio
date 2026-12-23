package com.isycat.cardstudio.startup

import com.isycat.cardstudio.shell.PanelCornerRadius
import com.isycat.compose.ui.AwtFonts
import java.awt.Color
import java.awt.Graphics2D
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.geom.Area
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

/**
 * The splash screen's look, drawn with Java2D so it can be both written out as the image the JVM shows the moment it
 * starts (before any of the app's code runs, see [SplashImage]) and drawn over at runtime to say what's happening.
 * The colours are the app theme's, and the font is the title bar's, Roboto, bundled, so the splash looks the same
 * whichever machine built it and whichever it runs on. Its corners are round as the app's panels are
 * ([PanelCornerRadius]), and transparent outside them.
 */
object SplashArt {
    const val WIDTH = 480
    const val HEIGHT = 260

    /** The strip along the bottom where what's happening is written, redrawn as it changes. */
    val statusStrip = Rectangle(0, HEIGHT - STATUS_HEIGHT, WIDTH, STATUS_HEIGHT)

    private val background = Color(0x1A1624) // a step above the theme's background, as raised things are
    private val border = Color(0x3A3248) // its outline variant
    private val track = Color(0x282236) // its surface variant
    private val name = Color(0xEEE9F7) // its text
    private val accent = Color(0xC9B1F1) // its lavender accent
    private val muted = Color(0xADA2C6) // its secondary text

    // The splash's outline, in its own pixels: the theme's corner radius at 1:1.
    private val outline: RoundRectangle2D.Float
        get() {
            val arc = PanelCornerRadius.value * 2
            return RoundRectangle2D.Float(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), arc, arc)
        }

    /** The whole splash, saying [status], on a transparent [g] where it's left untouched outside the round corners. */
    fun paint(g: Graphics2D, status: String) {
        smooth(g)
        g.color = background
        g.fill(outline)
        g.color = border
        // Half a pixel in, so the line's whole width is inside the outline.
        val arc = PanelCornerRadius.value * 2 - 1
        g.draw(RoundRectangle2D.Float(HALF_PIXEL, HALF_PIXEL, WIDTH - 1f, HEIGHT - 1f, arc, arc))

        val icon = runCatching { SplashArt::class.java.getResourceAsStream(ICON)?.use(ImageIO::read) }.getOrNull()
        val top = (HEIGHT - STATUS_HEIGHT - ICON_SIZE) / 2
        icon?.let { g.drawImage(it, MARGIN, top, ICON_SIZE, ICON_SIZE, null) }

        // "card" in the text colour and "STUDIO" in the accent, as the app is named.
        val left = MARGIN + ICON_SIZE + GAP
        g.font = AwtFonts.roboto(NAME_SIZE)
        val baseline = top + (ICON_SIZE + g.fontMetrics.ascent - g.fontMetrics.descent) / 2
        g.color = name
        g.drawString("card", left, baseline)
        g.color = accent
        g.drawString("STUDIO", left + g.fontMetrics.stringWidth("card"), baseline)

        paintStatus(g, status, progress = null)
    }

    /**
     * Just the status strip: [status], and how far along it is when [progress] (0 to 1) is known. Its background stays
     * inside the round corners and the border, so it never squares them off.
     */
    fun paintStatus(g: Graphics2D, status: String, progress: Float?) {
        smooth(g)
        val strip = statusStrip
        g.color = background
        val inside = Area(RoundRectangle2D.Float(1f, 1f, WIDTH - 2f, HEIGHT - 2f, outline.arcwidth - 2, outline.archeight - 2))
        inside.intersect(Area(Rectangle(strip.x, strip.y, strip.width, strip.height)))
        g.fill(inside)
        g.font = AwtFonts.roboto(STATUS_SIZE)
        g.color = muted
        g.drawString(status, MARGIN, strip.y + STATUS_BASELINE)
        val bar = RoundRectangle2D.Float(
            MARGIN.toFloat(),
            (strip.y + BAR_TOP).toFloat(),
            (WIDTH - 2 * MARGIN).toFloat(),
            BAR_HEIGHT,
            BAR_HEIGHT,
            BAR_HEIGHT,
        )
        g.color = track
        g.fill(bar)
        if (progress != null) {
            g.color = accent
            g.fill(RoundRectangle2D.Float(bar.x, bar.y, bar.width * progress.coerceIn(0f, 1f), bar.height, bar.height, bar.height))
        }
    }

    /** The splash as an image, saying [status]. */
    fun image(status: String): BufferedImage = BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB).also { image ->
        val g = image.createGraphics()
        try {
            paint(g, status)
        } finally {
            g.dispose()
        }
    }

    private fun smooth(g: Graphics2D) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
    }

    private const val ICON = "/app-icon-128.png"
    private const val MARGIN = 32
    private const val GAP = 20
    private const val ICON_SIZE = 96
    private const val NAME_SIZE = 44f
    private const val STATUS_HEIGHT = 64
    private const val STATUS_SIZE = 14f
    private const val STATUS_BASELINE = 26
    private const val BAR_TOP = 40
    private const val BAR_HEIGHT = 4f
    private const val HALF_PIXEL = 0.5f
}
