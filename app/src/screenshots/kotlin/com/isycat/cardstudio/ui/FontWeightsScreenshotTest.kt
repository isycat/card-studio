package com.isycat.cardstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/** The bundled Roboto has its own medium, bold and italic, so they aren't faked from the regular. */
@OptIn(ExperimentalTestApi::class)
class FontWeightsScreenshotTest {
    private val dir = File(System.getProperty("cardstudio.screenshotDir") ?: "build/screenshots").apply { mkdirs() }

    @Test
    fun `45 the bundled font's weights`() = runSkikoComposeUiTest(Size(500f, 260f), Density(1.25f)) {
        val styles = listOf(
            "regular" to (FontWeight.Normal to FontStyle.Normal),
            "medium" to (FontWeight.Medium to FontStyle.Normal),
            "bold" to (FontWeight.Bold to FontStyle.Normal),
            "italic" to (FontWeight.Normal to FontStyle.Italic),
        )
        setContent {
            CardStudioTheme {
                Column(Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp)) {
                    styles.forEach { (name, style) ->
                        Text(
                            "Print sheet 0123",
                            Modifier.testTag(name),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 20.sp,
                            fontWeight = style.first,
                            fontStyle = style.second,
                        )
                    }
                }
            }
        }
        waitForIdle()
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File(dir, "45-font-weights.png"))
        val images = styles.associate { (name, _) -> name to onNodeWithTag(name).captureToImage().toAwtImage() }
        listOf("medium", "bold", "italic").forEach { name ->
            assertTrue(differs(images.getValue("regular"), images.getValue(name)), "$name is drawn differently from regular")
        }
        assertTrue(differs(images.getValue("medium"), images.getValue("bold")), "bold is drawn differently from medium")
    }

    private fun differs(a: BufferedImage, b: BufferedImage): Boolean {
        if (a.width != b.width || a.height != b.height) return true
        return (0 until a.height).any { y -> (0 until a.width).any { x -> a.getRGB(x, y) != b.getRGB(x, y) } }
    }
}
