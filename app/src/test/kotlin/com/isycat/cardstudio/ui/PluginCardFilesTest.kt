package com.isycat.cardstudio.ui

import androidx.compose.runtime.Composable
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.io.Dialogs
import com.isycat.cardstudio.plugin.MicroApp
import com.isycat.cardstudio.plugin.MicroAppDocument
import com.isycat.cardstudio.plugin.MicroAppFileType
import com.isycat.cardstudio.plugin.MicroAppHost
import com.isycat.cardstudio.plugin.Plugin
import com.isycat.cardstudio.plugin.PluginCard
import com.isycat.cardstudio.plugin.PluginLayer
import com.isycat.cardstudio.plugins.PluginManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import java.awt.Color
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * "i can't drag a ptcgcard, etc. into a sheet" and "sheet does not allow me to navigate to the
 * card file for editing". A card maker's files are drawn by its tab for the sheet, and a card from one opens there again.
 */
class PluginCardFilesTest {
    private val dir = Files.createTempDirectory("plugin-cards").toFile()

    /** A card maker whose `.testcard` files hold a card's name; it draws one card a file, two for a "double" one. */
    private class Maker : MicroApp {
        override val id = "com.example.maker"
        override val title = "Test Card"
        val opened = mutableListOf<File>()
        override val documents: List<MicroAppDocument> get() = opened.map { MicroAppDocument(it.name, it.nameWithoutExtension) }

        override val fileTypes = listOf(MicroAppFileType("testcard", "Test Card"))

        override fun openFile(file: File, host: MicroAppHost): Boolean = opened.add(file)

        override suspend fun sheetCards(file: File, host: MicroAppHost): List<PluginCard> {
            val name = file.readText()
            require(name != "broken") { "it isn't a card" }
            val faces = if (name.startsWith("double")) listOf("front", "back") else listOf("front")
            return faces.map { face ->
                PluginCard("$name $face", listOf(PluginLayer("Color", picture(face, name.length), file.absolutePath)))
            }
        }

        @Composable
        override fun Icon() = Unit

        @Composable
        override fun Content(host: MicroAppHost) = Unit
    }

    private val maker = Maker()
    private val plugin = object : Plugin {
        override val name = "Maker"
        override val version = "1.0"
        override val microApps = listOf(maker)
    }
    private val state = AppState()
    private val running = Job()
    private val actions = testActions(
        state,
        Dialogs(PreferencesConfig(File(dir, "preferences.properties"))) { null },
        CoroutineScope(Dispatchers.Unconfined + running),
        PluginManager(File(dir, "plugins"), bundled = listOf(plugin)),
        openCardFile = { maker.openFile(it, NoHost) },
    )

    private fun settle() = runBlocking { running.children.toList().joinAll() }

    private fun card(name: String, text: String = name) = File(dir, name).apply { writeText(text) }

    private fun files(vararg files: File) = object : Transferable {
        override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)

        override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.javaFileListFlavor

        override fun getTransferData(flavor: DataFlavor) = files.toList()
    }

    @Test
    fun `a card maker's file dropped on the sheet adds its card, a card a face, its file the source`() {
        val pikachu = card("pikachu.testcard", "pikachu")
        val delver = card("delver.testcard", "double delver")
        actions.drop(files(pikachu, delver))
        settle()
        assertEquals(3, state.cards.size, "one card, then a double-faced one's two")
        assertEquals(
            listOf(pikachu, delver, delver).map { ImageSource.FromFile(it.absoluteFile) },
            state.cards.map { it.layers.single().image.source },
        )
        assertEquals(WIDTH, state.cards.first().layers.single().image.image.width)
        assertEquals("Added 3 cards", actions.status)
    }

    @Test
    fun `a card maker's file that can't be drawn is skipped with why`() {
        actions.drop(files(card("broken.testcard", "broken")))
        settle()
        assertTrue(state.cards.isEmpty())
        assertEquals("broken.testcard: it isn't a card", actions.status)
    }

    @Test
    fun `a card from a card maker's file opens there to edit`() {
        val pikachu = card("pikachu.testcard", "pikachu")
        actions.drop(files(pikachu))
        settle()
        val placed = state.cards.single()
        assertEquals(pikachu.absoluteFile, actions.cardFileOf(placed))
        actions.editSource(actions.cardFileOf(placed)!!)
        assertEquals(listOf(pikachu.absoluteFile), maker.opened)
    }

    /**
     * a card edited in its tab comes back on the sheet as it is now, when the sheet reloads it,
     * each face of a double-faced card as that face.
     */
    @Test
    fun `reloading a card from a card maker's file draws it again, each face as itself`() {
        val pikachu = card("pikachu.testcard", "pikachu")
        val delver = card("delver.testcard", "double delver")
        actions.drop(files(pikachu, delver))
        settle()
        pikachu.writeText("pikachu, edited")
        delver.writeText("double delver, edited")
        actions.reloadAll()
        settle()
        assertEquals("Reloaded 3 images", actions.status)
        val shown = state.cards.map { it.layers.single().image.image.getRGB(0, 0) }
        val expected = listOf("front" to "pikachu, edited", "front" to "double delver, edited", "back" to "double delver, edited")
            .map { (face, name) -> picture(face, name.length).getRGB(0, 0) }
        assertEquals(expected, shown)
    }

    private companion object {
        const val WIDTH = 28
        const val HEIGHT = 39

        // A face's picture, its colour from the face (red front, blue back) and its card's name's [length] (the green).
        fun picture(face: String, length: Int) = BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB).apply {
            val colour = Color(if (face == "front") 255 else 0, length * 8 % 256, if (face == "back") 255 else 0)
            createGraphics().apply {
                color = colour
                fillRect(0, 0, WIDTH, HEIGHT)
                dispose()
            }
        }
    }
}
