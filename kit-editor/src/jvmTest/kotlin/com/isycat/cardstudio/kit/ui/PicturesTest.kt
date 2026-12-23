package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import com.isycat.cardstudio.kit.editor.PictureStore
import com.isycat.cardstudio.kit.pictures.PictureSources
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.skia.Image as SkiaImage

@OptIn(ExperimentalTestApi::class)
class PicturesTest {
    private class Store : PictureStore<List<String>>(PictureSources()) {
        override fun sources(card: List<String>) = card

        override fun rename(card: List<String>, renames: Map<String, String>) = card.map { renames[it] ?: it }

        override fun without(card: List<String>, sources: Set<String>) = card - sources

        override fun stored(src: String): SkiaImage? = null

        override fun forgetStored(source: String) = Unit
    }

    private val dir = Files.createTempDirectory("pictures").toFile()

    @AfterTest
    fun tidy() {
        dir.deleteRecursively()
    }

    @Test
    fun `a picture's row says what it is, or that its file is gone`() = runSkikoComposeUiTest {
        val store = Store().apply { cardDir = dir }
        File(dir, "here.png").writeBytes(ByteArray(1))
        setContent {
            MaterialTheme {
                val reorder = rememberReorderState { _, _ -> }
                Column {
                    listOf("here.png", "gone.png").forEachIndexed { i, source ->
                        PictureRow(
                            store,
                            source,
                            pictureFileName(source),
                            "Behind the frame",
                            selected = false,
                            reorder,
                            place = i,
                            count = 2,
                            Dispatchers.Default,
                            onClick = {},
                            onRemove = {},
                        ) { _, _ -> }
                    }
                }
            }
        }
        onNodeWithText("here.png").assertExists()
        onNodeWithText("Behind the frame").assertExists()
        onNodeWithText("File not found").assertExists()
    }

    @Test
    fun `the colour group offers Reset only once something is changed`() = runSkikoComposeUiTest {
        var colour by mutableStateOf(PictureColour())
        var golden by mutableStateOf(false)
        val changed = mutableListOf<String>()
        setContent {
            MaterialTheme {
                Column {
                    PictureColourSettings(
                        colour,
                        { property, change ->
                            changed += property
                            colour = change(colour)
                        },
                        onReset = {
                            colour = PictureColour()
                            golden = false
                        },
                        extraChanged = golden,
                    ) {
                        SwitchRow("Golden", golden, { golden = it })
                    }
                }
            }
        }
        onNodeWithText("Reset").assertDoesNotExist()
        onAllNodes(isToggleable())[0].performClick()
        assertEquals(listOf("colorize"), changed)
        assertEquals(PictureColour(colorize = true), colour)
        onNodeWithText("Reset").performClick()
        assertEquals(PictureColour(), colour)
        onAllNodes(isToggleable())[1].performClick()
        onNodeWithText("Reset").assertExists()
    }
}
