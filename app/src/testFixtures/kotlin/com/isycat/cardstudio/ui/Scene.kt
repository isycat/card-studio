package com.isycat.cardstudio.ui

import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.LayerTag
import com.isycat.cardstudio.io.Dialogs
import com.isycat.cardstudio.plugins.PluginManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files

/** The app's state and actions, with config and plugin folders of their own: what a screenshot or the zoom benchmark shows. */
class Scene(recent: List<String> = emptyList(), scope: CoroutineScope = CoroutineScope(Dispatchers.Unconfined)) {
    val state = AppState(classify = { LayerTag.COLOR })
    private val dir = Files.createTempDirectory("scene").toFile()
    private val dialogs =
        Dialogs(PreferencesConfig(File(dir, "p.properties"))) { null }.apply {
            recent.reversed().forEach { name ->
                rememberProject(File(dir, "Decks/$name.cshproj").apply { parentFile.mkdirs() }.apply { writeText("") })
            }
        }
    val plugins = PluginManager(File(dir, "plugins"))
    val priorities = ExportPriorities()
    val actions = Actions(state, dialogs, scope, plugins, priorities, hostOf = { NoHost })
    val view: SheetView get() = actions.view

    fun examplePlugin() = plugins.install(File(System.getProperty("cardstudio.plugin.example"))).getOrThrow()

    fun eufyMakeExportPlugin() = plugins.install(File(System.getProperty("cardstudio.plugin.eufymake-export"))).getOrThrow()

    fun deck(cards: Int = 9, smaller: Boolean = false) {
        val images = (0 until cards).map { i -> if (smaller && i == 4) Art.small else Art.cards[i % Art.cards.size] }
        state.addCards(images)
        val foil = state.createTag("Gold foil")!!
        listOf(0, 2).forEach { i ->
            val card = state.cards[i]
            state.addLayer(card.id, Art.foil)
            state.setTag(card.id, 1, foil)
        }
    }
}

/** What a plugin tab is given where a test has no app around it: no sheet, and status messages go nowhere. */
object NoHost : com.isycat.cardstudio.plugin.MicroAppHost {
    override val projectName = ""
    override val cardCount = 0

    override fun showStatus(message: String) = Unit

    override val configDir: File = Files.createTempDirectory("plugin-config").toFile()

    override fun addCard(card: com.isycat.cardstudio.plugin.PluginCard) = Unit

    override fun writeCardFile(file: File, card: com.isycat.cardstudio.plugin.PluginCard) = Unit
}

/** Synthetic stand-ins for card art at the real size (4000 px tall), made once. */
object Art {
    private const val HUE_STEP = 0.21f

    val cards: List<LayerImage> = (0 until 4).map { card(it, 2857, 4000) }
    val small: LayerImage = card(4, 2500, 3500)
    val foil: LayerImage = foil(2857, 4000)
    val white: LayerImage = white(2857, 4000)

    /** A white underbase that fades out towards the bottom, for dithering to turn into dots. */
    private fun white(w: Int, h: Int): LayerImage {
        val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        image.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            paint = GradientPaint(0f, h * 0.35f, Color(255, 255, 255, 255), 0f, h.toFloat(), Color(255, 255, 255, 0))
            fillRoundRect(0, 0, w, h, w / 16, w / 16)
            dispose()
        }
        return LayerImage(ImageSource.FromFile(File("white.png")), image)
    }

    private fun card(seed: Int, w: Int, h: Int): LayerImage {
        val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        image.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            val hue = seed * HUE_STEP
            paint =
                GradientPaint(
                    0f,
                    0f,
                    Color.getHSBColor(hue, 0.5f, 0.95f),
                    w.toFloat(),
                    h.toFloat(),
                    Color.getHSBColor(hue + 0.25f, 0.65f, 0.55f),
                )
            fillRoundRect(0, 0, w, h, w / 16, w / 16)
            color = Color(255, 255, 255, 70)
            fillRoundRect(w / 16, h / 7, w - w / 8, h * 9 / 20, w / 40, w / 40)
            color = Color.WHITE
            font = Font(Font.SANS_SERIF, Font.BOLD, h / 16)
            drawString("Card ${seed + 1}", w / 14, h / 10)
            color = Color(255, 255, 255, 150)
            repeat(4) { i -> fillRoundRect(w / 14, h * 13 / 20 + i * h / 16, w - w / 7 - (i % 2) * w / 4, h / 32, h / 64, h / 64) }
            dispose()
        }
        return LayerImage(ImageSource.FromFile(File("card-${seed + 1}.png")), image)
    }

    private fun foil(w: Int, h: Int): LayerImage {
        val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        image.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            color = Color(0xE6, 0xC2, 0x5A, 230)
            stroke = BasicStroke(w / 40f)
            drawRoundRect(w / 80, w / 80, w - w / 40, h - w / 40, w / 16, w / 16)
            dispose()
        }
        return LayerImage(ImageSource.FromFile(File("foil.png")), image)
    }
}

/** The actions of one project, with plugins of a folder of their own and no app around them. */
fun testActions(
    state: AppState,
    dialogs: Dialogs,
    scope: CoroutineScope,
    plugins: PluginManager = PluginManager(Files.createTempDirectory("plugins").toFile()),
    priorities: ExportPriorities = ExportPriorities(),
    openCardFile: (File) -> Boolean = { false },
): Actions = Actions(state, dialogs, scope, plugins, priorities, hostOf = { NoHost }, openCardFile = openCardFile)
