package com.isycat.cardstudio.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.core.Fill
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.PageFrame
import com.isycat.cardstudio.core.Spacing
import com.isycat.cardstudio.core.areas
import com.isycat.cardstudio.io.Dialogs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.awt.BasicStroke
import java.awt.Color
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * "fill gaps is creating these awful artifacts on the sides and corners (img 1 is where 4 cards
 * meet)". The preview stretched the outermost row of a halved screen copy, so the gaps showed the card's soft rim and
 * outline blended in, differently at each zoom. Now it stretches the colours the export does, at any zoom.
 */
@OptIn(ExperimentalTestApi::class)
class FillPreviewTest {
    @Test
    fun `where four cards meet, the preview's gaps are the cards' border at any zoom`() =
        runSkikoComposeUiTest(Size(2000f, 1200f), Density(1f)) {
            val state = AppState()
            val dialogs = Dialogs(PreferencesConfig(File(Files.createTempDirectory("fill").toFile(), "p.properties"))) { null }
            val actions = testActions(state, dialogs, CoroutineScope(Dispatchers.Unconfined))
            val view = actions.view
            state.addCards(List(4) { LayerImage(ImageSource.Pasted(), drawnCard()) })
            state.spacing = Spacing.gap(3.0)
            state.fill = Fill()
            // A page just big enough for the four cards two by two, so all four meet at one point.
            state.frame = PageFrame.custom(PAGE_WIDTH_MM, PAGE_HEIGHT_MM)
            setContent { CardStudioTheme { SheetScreen(actions) } }
            settle()

            val areas = state.layout!!.areas(state.cards.map { it.sheetCard }, page = 0, state.fill).sortedBy { it.cardIndex }
            assertEquals(4, areas.size)
            assertTrue(areas[1].left > areas[0].right && areas[2].top > areas[0].bottom, "two by two: $areas")
            val junction = Offset((areas[0].right + areas[1].left) / 2f, (areas[0].bottom + areas[2].top) / 2f)
            for (scale in listOf(1f, 0.5f, 0.2f)) {
                view.zoom(scale / view.scale)
                view.centreOn(junction)
                settle()
                val shot = captureToImage().toAwtImage()
                val bad = mutableListOf<String>()
                // The gap between the cards, across and down, inside its edges by a pixel (where the screen blends), near
                // the junction in the middle of the view, clear of the controls round its edges.
                val sheet = onNodeWithTag("sheet").fetchSemanticsNode().positionInRoot
                fun onScreen(point: Offset) = sheet + view.toScreen(point)
                val middle = onScreen(junction)
                fun check(left: Int, top: Int, right: Int, bottom: Int) {
                    val a = onScreen(Offset(left.toFloat(), top.toFloat()))
                    val b = onScreen(Offset(right.toFloat(), bottom.toFloat()))
                    for (y in ceil(a.y).toInt() + 1 until floor(b.y).toInt() - 1) {
                        for (x in ceil(a.x).toInt() + 1 until floor(b.x).toInt() - 1) {
                            if (abs(x - middle.x) > NEAR || abs(y - middle.y) > NEAR) continue
                            val pixel = shot.getRGB(x, y)
                            if (!isBorder(pixel)) bad += "$x,$y=${Integer.toHexString(pixel)}"
                        }
                    }
                }
                check(areas[0].right, areas[0].top, areas[1].left, areas[2].bottom)
                check(areas[0].left, areas[0].bottom, areas[1].right, areas[2].top)
                // Each zoom's view, for review: build/fill-preview/<zoom>.png.
                javax.imageio.ImageIO.write(shot, "png", File("build/fill-preview").apply { mkdirs() }.resolve("$scale.png"))
                assertTrue(bad.isEmpty(), "at ${scale}x, ${bad.size} gap pixels aren't a border colour, first ${bad.take(5)}")
            }
        }

    private fun SkikoComposeUiTest.settle() {
        repeat(SETTLE_ROUNDS) {
            waitForIdle()
            waitUntil(timeoutMillis = TIMEOUT_MS) { !Previews.busy && !ProcessedPreviews.busy }
            mainClock.advanceTimeBy(ANIMATION_MS)
        }
        waitForIdle()
    }

    /**
     * A card as a generator draws one: a silver border shading from left to right, rounded corners, a soft rim, a dark
     * outline just inside it, and a picture in the middle.
     */
    private fun drawnCard() = BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB).apply {
        createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
            paint = GradientPaint(0f, 0f, LIGHT_SILVER, WIDTH.toFloat(), 0f, DARK_SILVER)
            fill(RoundRectangle2D.Double(RIM, RIM, WIDTH - 2 * RIM, HEIGHT - 2 * RIM, 80.0, 80.0))
            color = OUTLINE
            stroke = BasicStroke(3f)
            draw(RoundRectangle2D.Double(RIM + 2, RIM + 2, WIDTH - 2 * RIM - 4, HEIGHT - 2 * RIM - 4, 76.0, 76.0))
            color = PICTURE
            fillRect(60, 60, WIDTH - 120, HEIGHT - 120)
            dispose()
        }
    }

    private fun isBorder(pixel: Int): Boolean {
        if (pixel ushr 24 != 255) return false
        val channels = listOf(pixel shr 16 and 0xFF, pixel shr 8 and 0xFF, pixel and 0xFF)
        // The border's shading runs from the light silver to the dark; anything between, give or take.
        return (0..SHADES).any { step ->
            val t = step.toDouble() / SHADES
            val shade = listOf(LIGHT_SILVER.red, LIGHT_SILVER.green, LIGHT_SILVER.blue)
                .zip(listOf(DARK_SILVER.red, DARK_SILVER.green, DARK_SILVER.blue)) { a, b -> a + (b - a) * t }
            shade.zip(channels).all { (e, a) -> abs(e - a) <= TOLERANCE }
        }
    }

    private companion object {
        const val WIDTH = 900
        const val HEIGHT = 1260
        const val RIM = 0.4
        const val SHADES = 50
        const val NEAR = 120
        const val PAGE_WIDTH_MM = 47.0
        const val PAGE_HEIGHT_MM = 63.0
        const val TOLERANCE = 6
        const val SETTLE_ROUNDS = 3
        const val TIMEOUT_MS = 20_000L
        const val ANIMATION_MS = 1_000L
        val LIGHT_SILVER = Color(200, 200, 205)
        val DARK_SILVER = Color(150, 150, 160)
        val OUTLINE = Color(40, 40, 40)
        val PICTURE = Color(90, 40, 150)
    }
}
