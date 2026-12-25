package com.isycat.cardstudio.plugins

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.isycat.cardstudio.host.PluginDocument
import com.isycat.cardstudio.host.PluginsModule
import com.isycat.cardstudio.host.StudioColors
import com.isycat.cardstudio.shell.ViewportBackground
import com.isycat.cardstudio.studioProgram
import com.isycat.cardstudio.ui.IconMatch
import com.isycat.editormodule.host.HostDocuments
import com.isycat.editormodule.host.InputRouter
import com.isycat.editormodule.host.hostMenu
import org.junit.jupiter.api.Assumptions.assumeTrue
import toolkit.appshell.keys.KeyChord
import toolkit.appshell.keys.KeyCodes
import toolkit.ui.WindowControls
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The window as the editor host draws it, with the installed card makers: the new tab's layout, each of its buttons
 * opening what it names, and the colours of the window, the side panes and the viewport. Pictures go to
 * build/host-screen. Skipped without the card makers.
 */
@OptIn(ExperimentalTestApi::class)
class HostScreenTest {
    private val makers = InstalledCardMakers()
    private val out = File("build/host-screen").apply { mkdirs() }

    private fun host(density: Float = 1f, controls: WindowControls? = null, test: SkikoComposeUiTest.(HostDocuments) -> Unit) {
        assumeTrue(makers.available, "the card makers aren't installed in ${makers.installedPath}")
        assertEquals(emptyList(), makers.plugins.loadAll())
        val services = makers.services()
        var documents: HostDocuments? = null
        var router: InputRouter? = null
        runSkikoComposeUiTest(Size(WIDTH.toFloat(), HEIGHT.toFloat()), Density(density)) {
            setContent {
                HostUnderTest(services, controls) { state, keys ->
                    documents = state
                    router = keys
                }
            }
            waitForIdle()
            keys = checkNotNull(router)
            test(checkNotNull(documents))
        }
    }

    private fun SkikoComposeUiTest.picture(name: String): BufferedImage =
        captureToImage().toAwtImage().also { ImageIO.write(it, "png", out.resolve("$name.png")) }

    private fun SkikoComposeUiTest.bounds(tag: String): Rect = onNodeWithTag(tag).getBoundsInRoot().let {
        Rect(it.left.value, it.top.value, it.right.value, it.bottom.value)
    }

    private val makerTags get() = makers.games.map { "new-tab-${PluginsModule.typeId(makers.tool(it))}" }

    @Test
    fun `the new tab has a large outlined button for each kind of document, centred in the window`() = host {
        picture("new-tab")
        val tags = listOf(SHEET_TAG) + makerTags
        val buttons = tags.map { bounds(it) }
        buttons.forEach { button ->
            assertTrue(button.width >= LARGE && button.height >= LARGE, "a new-tab button is large: $button")
        }
        val row = buttons.reduce { a, b ->
            Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))
        }
        val screen = bounds("new-tab")
        assertTrue(abs(row.center.x - screen.center.x) <= 1f, "the buttons are centred across: $row in $screen")
        assertTrue(abs(screen.center.x - WIDTH / 2f) <= 1f, "the new tab spans the window: $screen")
        assertTrue(
            screen.bottom >= HEIGHT - NEW_TAB_PADDING - 1 && screen.top < HEIGHT / 10f,
            "the new tab fills the window below the bar: $screen",
        )
        assertTrue(abs(row.center.y - screen.center.y) <= screen.height / 6, "the buttons sit in the middle down: $row in $screen")
        onNodeWithTag("new-tab").assertExists()
    }

    @Test
    fun `each new-tab button opens what it names`() = host { documents ->
        onNodeWithTag(SHEET_TAG).performClick()
        waitForIdle()
        onNodeWithTag("sheet").assertExists()
        picture("sheet")
        for (game in makers.games) {
            val app = makers.tool(game)
            documents.showStart()
            waitForIdle()
            onNodeWithTag("new-tab-${PluginsModule.typeId(app)}").performClick()
            waitUntil(timeoutMillis = MAKER_MILLIS) {
                val front = documents.front as? PluginDocument
                front?.app === app && front.documentId != null && app.documents.any { it.id == front.documentId }
            }
            waitForIdle()
            picture("new-$game")
        }
        val makersOpen = documents.documents.filterIsInstance<PluginDocument>().map { it.app }
        assertEquals(makers.games.map { makers.tool(it) }, makersOpen, "one tab for each card maker, none twice")
    }

    @Test
    fun `the tab keys open the new tab, switch and close tabs, and closing the last shows the new tab`() = host { documents ->
        onNodeWithTag(SHEET_TAG).performClick()
        waitForIdle()
        val sheet = checkNotNull(documents.front) { "the sheet opened" }
        ctrl(KeyCodes.T)
        assertEquals(null, documents.front, "Ctrl+T shows the new tab")
        onNodeWithTag(SHEET_TAG).performClick()
        waitForIdle()
        val second = checkNotNull(documents.front)
        ctrl(KeyCodes.TAB)
        assertEquals(sheet, documents.front, "Ctrl+Tab goes to the next tab, round to the first")
        ctrl(KeyCodes.W)
        ctrl(KeyCodes.W)
        assertTrue(second !in documents.documents && documents.documents.isEmpty(), "Ctrl+W closes the tab in front")
        assertEquals(null, documents.front, "with the last tab closed, the new tab shows")
        onNodeWithTag("new-tab").assertExists()
    }

    private lateinit var keys: InputRouter

    /** Ctrl and [key] pressed in the window with nothing in it holding the keyboard, as the window passes such keys on. */
    private fun SkikoComposeUiTest.ctrl(key: Int) {
        runOnUiThread { keys.only(KeyChord(key, control = true)) }
        waitForIdle()
    }

    @Test
    fun `the menu has every entry the menu had before the host`() = host { documents ->
        val labels = hostMenu(documents, studioProgram(makers.services()), {}).mapNotNull { it.label }
        val before = listOf("New…", "Open…", "Save", "Save as…", "Undo", "Redo", "Load plugin…", "Preferences…")
        assertEquals(emptyList(), before - labels.toSet(), "missing from the menu, which has $labels")
    }

    @Test
    fun `the window, panes and viewport have cardSTUDIO's colours`() = host { _ ->
        val start = picture("colours-new-tab")
        assertEquals(StudioColors.window.argb, start.getRGB(WIDTH / 2, HEIGHT - 20), "the new tab's background")
        assertEquals(StudioColors.header.argb, start.getRGB(WIDTH / 2, 4), "the title bar")
        onNodeWithTag(SHEET_TAG).performClick()
        waitForIdle()
        val sheet = picture("colours-sheet")
        val viewport = bounds("sheet")
        assertEquals(
            ViewportBackground.argb,
            sheet.getRGB(viewport.left.toInt() + 30, viewport.bottom.toInt() - 70),
            "the sheet's viewport",
        )
        assertEquals(StudioColors.panel.argb, sheet.getRGB(10, viewport.bottom.toInt() - 40), "the left pane")
    }

    @Test
    fun `the tab bar has the title bar's greys and the lavender accent, and no blue`() = host { documents ->
        onNodeWithTag(SHEET_TAG).performClick()
        waitForIdle()
        documents.showStart()
        waitForIdle()
        onNodeWithTag(makerTags.first()).performClick()
        waitUntil(timeoutMillis = MAKER_MILLIS) { (documents.front as? PluginDocument)?.documentId != null }
        waitForIdle()
        val window = picture("tab-bar")
        val bar = (0 until window.width).flatMap { x -> (0 until TAB_BAR).map { y -> window.getRGB(x, y) } }.toSet()
        val colours = StudioColors
        assertTrue(colours.header.argb in bar, "the bar is the title bar's grey")
        assertTrue(colours.window.argb in bar, "the tab in front is the window's plum")
        assertTrue(colours.accent.argb in bar, "the tab in front is marked in lavender")
        assertEquals(emptyList(), bar.filter(::blue).map { "#%06x".format(it and 0xFFFFFF) }, "blue in the tab bar")
        documents.showStart()
        waitForIdle()
        // The whole window with the new tab in front: chrome only (a card maker's own content may be blue, as MTG's mana).
        val start = picture("tab-bar-start")
        val blues = (0 until start.height).sumOf { y -> (0 until start.width).count { x -> blue(start.getRGB(x, y)) } }
        assertEquals(0, blues, "blue pixels in the window with the new tab in front")
    }

    @Test
    fun `the Windows title bar shows cardSTUDIO's icon`() = host(ICON_DENSITY, StillWindow) { _ ->
        val window = picture("title-bar")
        // The bar's start, as Windows shows it: the icon, then the name.
        val start = window.getSubimage(0, 0, (ICON_AREA * ICON_DENSITY).toInt(), (TAB_BAR * ICON_DENSITY).toInt())
        ImageIO.write(start, "png", out.resolve("title-bar-icon.png"))
        val header = StudioColors.header.argb
        val accent = StudioColors.accent.argb
        // How far each pixel is from the bar's grey toward the accent the icon is drawn in.
        val coverage = { argb: Int -> (distance(argb, header) / distance(accent, header)).coerceIn(0.0, 1.0) }
        val similarity = IconMatch.similarity(start, IconMatch.cardStudio, coverage)
        assertTrue(similarity > ICON_SIMILARITY, "the title bar's icon is not cardSTUDIO's: similarity %.3f".format(similarity))
    }

    private fun distance(a: Int, b: Int): Double {
        fun channel(shift: Int) = ((a shr shift and 0xFF) - (b shr shift and 0xFF)).toDouble()
        return kotlin.math.sqrt(channel(16) * channel(16) + channel(8) * channel(8) + channel(0) * channel(0))
    }

    // A window that stays where it is: the title bar's buttons are drawn, never pressed.
    private object StillWindow : WindowControls {
        override val maximised = false

        override fun minimise() = Unit

        override fun toggleMaximised() = Unit

        override fun move() = Unit
    }

    /** Whether [argb] is a blue: hue 190 to 240 degrees, clearly coloured. The lavender accent is 262. */
    private fun blue(argb: Int): Boolean {
        val hsb = java.awt.Color.RGBtoHSB(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF, null)
        return hsb[0] * 360 in 190f..240f && hsb[1] > 0.25f && hsb[2] > 0.3f
    }

    private val androidx.compose.ui.graphics.Color.argb: Int get() = (value shr 32).toInt()

    private companion object {
        const val WIDTH = 1600

        // The tab bar's height at density 1.
        const val TAB_BAR = 40
        const val HEIGHT = 1000
        const val SHEET_TAG = "new-tab-cardstudio.sheet"
        const val LARGE = 160f

        // The new tab keeps this far from the window's edges.
        const val NEW_TAB_PADDING = 32
        const val MAKER_MILLIS = 60_000L

        // The title bar drawn large enough to compare its 18 dp icon's shape; the icon stands in its first 36 dp.
        const val ICON_DENSITY = 4f
        const val ICON_AREA = 36
        const val ICON_SIMILARITY = 0.75
    }
}
