package com.isycat.cardstudio.plugins

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.core.CardSize
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.io.Dialogs
import com.isycat.cardstudio.ui.CardStudioTheme
import com.isycat.cardstudio.ui.SheetScreen
import com.isycat.cardstudio.ui.testActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * "i can't drag a ptcgcard, etc. into a sheet", "sheet does not allow me to navigate to the card
 * file for editing" and "pokemon and magic cards might be 88.9x63.5/64/64.2 in our creators instead of 88x63". With the
 * real card makers: each one's file dropped on the sheet is drawn there at 63 x 88 mm, and Edit card opens it in its
 * maker. Uses the card makers installed beside the exe; skipped without them.
 */
@OptIn(ExperimentalTestApi::class)
class CardMakerFilesTest {
    private val makers = InstalledCardMakers()

    private fun files(vararg files: File) = object : Transferable {
        override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)

        override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.javaFileListFlavor

        override fun getTransferData(flavor: DataFlavor) = files.toList()
    }

    @Test
    fun `each card maker's file dropped on the sheet prints 63 by 88 mm and Edit card hands it to the host`() {
        assumeTrue(makers.available, "the card makers aren't installed in ${makers.installedPath}")
        assertEquals(emptyList(), makers.plugins.loadAll())
        val cards = File(makers.dir, "cards").apply { mkdirs() }
        val mew = File(cards, "Mew.ptcgcard").apply {
            writeText("version: 1\ndesign:\n  type: psychic\n  subtype: basic\nname: Mew\nhp: \"60\"\n")
        }
        val bolt = File(cards, "Bolt.mtgcard").apply { writeText("version: 1\nname: Bolt\n") }
        val riven = File(cards, "Riven.rbcard").apply { writeText("version: 1\nname: Riven\nsubtitle: Deserter\n") }
        val services = makers.services()
        val state = AppState()
        val opened = mutableListOf<File>()
        val actions = testActions(
            state,
            Dialogs(services.prefs) { null },
            CoroutineScope(Dispatchers.Unconfined),
            makers.plugins,
            openCardFile = {
                opened += it
                true
            },
        )

        runSkikoComposeUiTest(Size(1600f, 1000f), Density(1f)) {
            setContent { CardStudioTheme { SheetScreen(actions) } }
            actions.drop(files(mew, bolt, riven))
            // The drop reads and draws in the background; the card makers draw on the UI thread's turn.
            waitUntil(timeoutMillis = 120_000) { state.cards.size == 3 }
            waitForIdle()
            ImageIO.write(captureToImage().toAwtImage(), "png", File("build/card-maker-files").apply { mkdirs() }.resolve("sheet.png"))

            val standard = CardSize.REFERENCE
            for ((card, file) in state.cards.zip(listOf(mew, bolt, riven))) {
                assertTrue(card.layers.isNotEmpty(), "${file.name} has layers")
                for (layer in card.layers) {
                    assertEquals(standard, layer.image.size, "${file.name}'s ${layer.tag.name} layer is 63 x 88 mm")
                    assertEquals(ImageSource.FromFile(file.absoluteFile), layer.image.source)
                }
            }
            for ((card, file) in state.cards.zip(listOf(mew, bolt, riven))) {
                actions.editSource(actions.cardFileOf(card)!!)
            }
            assertEquals(listOf(mew, bolt, riven).map { it.absoluteFile }, opened.map { it.absoluteFile }, "Edit card opens each file")
        }
    }
}
