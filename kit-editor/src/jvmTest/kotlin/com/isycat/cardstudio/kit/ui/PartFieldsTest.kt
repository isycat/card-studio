package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import com.isycat.cardstudio.kit.card.CardFiles
import com.isycat.cardstudio.kit.editor.CardDocument
import com.isycat.cardstudio.kit.editor.PictureStore
import com.isycat.cardstudio.kit.editor.PluginPrefs
import com.isycat.cardstudio.kit.pictures.PictureSources
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Image
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PartFieldsTest {
    private object Names : PictureSources(), CardFiles<String> {
        override fun read(file: File) = file.readText()

        override fun write(card: String, file: File) = file.writeText(card)

        override fun withWholePaths(card: String, cardDir: File) = card

        override fun encode(card: String) = card

        override fun decode(text: String) = text
    }

    private class Store : PictureStore<String>(Names) {
        override fun sources(card: String) = emptyList<String>()

        override fun rename(card: String, renames: Map<String, String>) = card

        override fun without(card: String, sources: Set<String>) = card

        override fun stored(src: String): Image? = null

        override fun forgetStored(source: String) = Unit
    }

    private object Fields : PartMap {
        override fun fieldOf(part: String) = part.substringBefore(':')

        override fun sectionOf(field: String) = "card"

        override fun focusesOnPick(field: String) = true
    }

    private val dir = Files.createTempDirectory("parts").toFile()
    private val document = CardDocument(PluginPrefs(File(dir, PluginPrefs.FILE_NAME)), Store(), Names)
    private val fields = PartFields(document, Fields)

    /** the card plugins find a part's field through the kit. */
    @Test
    fun `a composed field is found and shown, and a part with no field is not`() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalPartFields provides fields) {
                Column { Text("Name", Modifier.partField("name")) }
            }
        }
        waitForIdle()
        assertTrue(fields.has("name"))
        assertTrue(runOnIdle { runBlocking { fields.show("name", focus = false) } })
        assertFalse(fields.has("hp"))
        assertFalse(runBlocking { fields.show("hp", focus = false) })
    }

    /**
     * every keystroke recomposed every field in the panels, as a field's modifier was a new one each
     * time. It's the same one while the field is, so an unchanged field skips recomposing.
     */
    @Test
    fun `a field's modifier is the same one each time its panel recomposes`() = runComposeUiTest {
        val text = mutableStateOf("Pikachu")
        val modifiers = mutableListOf<Modifier>()
        setContent {
            CompositionLocalProvider(LocalPartFields provides fields) {
                // Read here, as a panel reads the card, so each change recomposes this and gives the field again.
                val shown = text.value
                modifiers += Modifier.partField("name")
                Text(shown)
            }
        }
        waitForIdle()
        text.value = "Raichu"
        waitForIdle()
        assertEquals(2, modifiers.size)
        assertEquals(modifiers[0], modifiers[1])
    }
}
