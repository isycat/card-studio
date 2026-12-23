package com.isycat.cardstudio.host

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.plugins.PluginManager
import com.isycat.cardstudio.studioProgram
import com.isycat.cardstudio.ui.IconMatch
import com.isycat.editormodule.app.AppIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * cardSTUDIO's icon on the editor host: the program's vector icon, which the frame draws in the Windows title bar, on
 * every window and in the taskbar, is cardSTUDIO's own picture (app-icon-128.png, the exe's icon), not another glyph.
 */
class StudioIconTest {
    private val dir = Files.createTempDirectory("studio-icon").toFile()
    private val services = StudioServices(
        PreferencesConfig(File(dir, "preferences.properties")),
        PluginManager(File(dir, "plugins")),
        CoroutineScope(Dispatchers.Unconfined),
    )
    private val out = File("build/studio-icon").apply { mkdirs() }

    @Test
    fun `the program's icon is cardSTUDIO's icon`() {
        assertSame(StudioIcon, studioProgram(services).icon)
    }

    @Test
    fun `the vector draws app-icon-128_png, less its margin`() {
        val side = 128 - 2 * STUDIO_ICON_MARGIN
        val drawn = draw(StudioIcon, side)
        val picture = IconMatch.cardStudio.getSubimage(STUDIO_ICON_MARGIN, STUDIO_ICON_MARGIN, side, side)
        var difference = 0.0
        for (y in 0 until side) for (x in 0 until side) difference += abs((drawn.getRGB(x, y) ushr 24) - (picture.getRGB(x, y) ushr 24))
        val mean = difference / (side * side * 255)
        assertTrue(mean < MAX_MEAN_ALPHA_DIFFERENCE, "mean coverage difference %.4f".format(mean))
        val similarity = IconMatch.similarity(drawn, picture)
        println("vector at 128 px: mean coverage difference %.4f, similarity %.3f".format(mean, similarity))
        assertTrue(similarity > SAME_SHAPE, "similarity %.3f".format(similarity))
    }

    @Test
    fun `the window and taskbar icon the frame makes is cardSTUDIO's icon at every size`() {
        val program = studioProgram(services)
        // Large enough to compare shapes by: below 64 pixels the strokes are a pixel or two, snapped to the grid.
        for (size in listOf(64, 128, 256)) {
            val icon = AppIcons.render(checkNotNull(program.icon), size, program.accent)
            javax.imageio.ImageIO.write(icon, "png", File(out, "window-icon-$size.png"))
            val similarity = IconMatch.similarity(icon, IconMatch.cardStudio)
            println("window icon at $size px: similarity %.3f".format(similarity))
            assertTrue(similarity > SMALL_SAME_SHAPE, "at $size px: similarity %.3f".format(similarity))
        }
    }

    @Test
    fun `the comparison tells another glyph apart`() {
        val grid = draw(Icons.Default.GridView, 128)
        val similarity = IconMatch.similarity(grid, IconMatch.cardStudio)
        println("sheet grid: similarity %.3f".format(similarity))
        assertTrue(similarity < OTHER_SHAPE, "the sheet's grid scored %.3f".format(similarity))
    }

    private fun draw(icon: ImageVector, size: Int): BufferedImage {
        val scene = ImageComposeScene(size, size) {
            Image(
                rememberVectorPainter(icon),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                colorFilter = ColorFilter.tint(Color.Black),
            )
        }
        try {
            return scene.render().toComposeImageBitmap().toAwtImage()
        } finally {
            scene.close()
        }
    }

    private companion object {
        const val MAX_MEAN_ALPHA_DIFFERENCE = 0.012
        const val SAME_SHAPE = 0.9
        const val SMALL_SAME_SHAPE = 0.75
        const val OTHER_SHAPE = 0.5
    }
}
