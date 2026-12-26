package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import com.isycat.cardstudio.kit.editor.TestCard
import com.isycat.cardstudio.kit.editor.TestStack
import com.isycat.cardstudio.kit.editor.testSession
import com.isycat.compose.ditto.PanelSpec
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class PicturesTest {
    private val dir = Files.createTempDirectory("pictures").toFile()

    @AfterTest
    fun tidy() {
        dir.deleteRecursively()
    }

    @Test
    fun `the Artwork panel lists pictures top first, says which file is gone, and a picked one has its panels`() = runSkikoComposeUiTest {
        val here = File(dir, "here.png").apply { writeBytes(ByteArray(1)) }.path
        val gone = File(dir, "gone.png").path
        val session = testSession(TestCard("Mew", listOf(here, gone)))
        val document = session.editor
        val panels = object : PicturePanels<TestCard, String>(
            document,
            session.actions,
            document.pictures,
            Dispatchers.Default,
            TestStack,
        ) {
            override fun detail(card: TestCard, index: Int, layer: String) = "Behind the frame"
        }

        fun shown(): List<PanelSpec> = panels.of(document.card)
        setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalPartFields provides session.fields) {
                Column { shown().first().let { panel -> panel.content(this) } }
            }
        }
        waitForIdle()
        onNodeWithText("Behind the frame").assertExists()
        onNodeWithText("File not found").assertExists()
        assertEquals(listOf("Artwork"), shown().map { it.title })
        onNodeWithText("here.png").performClick()
        waitForIdle()
        assertEquals("art:0", document.picked)
        assertEquals(listOf("Artwork", "Picture 2", "Colour"), shown().map { it.title })
    }
}
