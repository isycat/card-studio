package com.isycat.cardstudio.plugins

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.isycat.cardstudio.host.PluginDocument
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Each installed card maker as a tab of the editor host: a new document appears in the plugin's documents, the host's
 * document for it draws the maker's editor, and closing it removes the plugin's document. Skipped without the card makers.
 */
@OptIn(ExperimentalTestApi::class)
class CardMakerHostTest {
    private val makers = InstalledCardMakers()

    @Test
    fun `each card maker's new document draws its editor in the host and closes`() {
        assumeTrue(makers.available, "the card makers aren't installed in ${makers.installedPath}")
        assertEquals(emptyList(), makers.plugins.loadAll())
        val services = makers.services()
        val out = File("build/card-maker-host").apply { mkdirs() }
        for (game in makers.games) {
            val app = makers.tool(game)
            var document by mutableStateOf<PluginDocument?>(null)

            runSkikoComposeUiTest(Size(1600f, 1000f), Density(1f)) {
                // The maker's screen is up before it makes a document, as it is when picked from the host's new tab.
                setContent { document?.Content(Modifier) ?: app.Content(services.hostFor(app)) }
                waitForIdle()
                app.newDocument()
                val id = checkNotNull(app.frontDocument) { "$game has a document after new" }
                document = PluginDocument(services, app, id)
                waitForIdle()
                assertTrue(document!!.title.isNotBlank(), "$game's tab has a title")
                assertFalse(document!!.dirty, "$game's new document has nothing unsaved")
                ImageIO.write(captureToImage().toAwtImage(), "png", out.resolve("$game.png"))
            }

            val opened = checkNotNull(document)
            opened.close()
            assertTrue(app.documents.none { it.id == opened.documentId }, "$game's document is closed")
        }
    }
}
