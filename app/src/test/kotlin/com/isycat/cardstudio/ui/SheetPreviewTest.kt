package com.isycat.cardstudio.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.LayerTag
import com.isycat.cardstudio.io.Dialogs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SheetPreviewTest {
    /** "middle click needs to drag navigate the sheet no matter where you click". */
    @Test
    fun `a middle-drag over a card pans the sheet and leaves the card alone`() = runSkikoComposeUiTest(Size(1400f, 900f), Density(1f)) {
        val state = AppState()
        val dialogs = Dialogs(PreferencesConfig(File(Files.createTempDirectory("pan").toFile(), "p.properties"))) { null }
        val actions = testActions(state, dialogs, CoroutineScope(Dispatchers.Unconfined))
        val view = actions.view
        state.addCards(listOf(LayerImage(ImageSource.Pasted(), BufferedImage(2857, 4000, BufferedImage.TYPE_INT_ARGB))))
        setContent { CardStudioTheme { SheetScreen(actions) } }
        waitForIdle()

        val before = view.origin
        val card = view.toScreen(Offset(state.layout!!.placements[0].xPx + 100f, state.layout!!.placements[0].yPx + 100f))
        onNodeWithTag("sheet").performMouseInput {
            moveTo(card)
            press(MouseButton.Tertiary)
            moveBy(Offset(60f, 40f))
            moveBy(Offset(40f, 10f))
            release(MouseButton.Tertiary)
        }
        waitForIdle()

        val moved = view.origin - before
        assertEquals(100f, moved.x, PIXEL_TOLERANCE)
        assertEquals(50f, moved.y, PIXEL_TOLERANCE)
        assertTrue(state.selected.isEmpty(), "the card under the middle button isn't selected")
    }

    /** layers are ordered by dragging the chips above the preview. */
    @Test
    fun `dragging a layer chip past another restacks the layers`() = runSkikoComposeUiTest(Size(1400f, 900f), Density(1f)) {
        val state = AppState()
        val dialogs = Dialogs(PreferencesConfig(File(Files.createTempDirectory("chips").toFile(), "p.properties"))) { null }
        val actions = testActions(state, dialogs, CoroutineScope(Dispatchers.Unconfined))
        val image = { LayerImage(ImageSource.Pasted(), BufferedImage(286, 400, BufferedImage.TYPE_INT_ARGB)) }
        state.addCards(listOf(image()))
        val card = state.cards[0]
        state.setTag(card.id, 0, LayerTag.COLOR)
        state.addLayer(card.id, image(), LayerTag.WHITE)
        setContent { CardStudioTheme { SheetScreen(actions) } }
        waitForIdle()
        assertEquals(listOf(LayerTag.WHITE, LayerTag.COLOR), state.usedTags)

        onNodeWithTag("layer-chip-Color").performMouseInput {
            moveTo(center)
            press()
            repeat(DRAG_STEPS) { moveBy(Offset(-DRAG_STEP, 0f)) }
            release()
        }
        waitForIdle()

        assertEquals(listOf(LayerTag.COLOR, LayerTag.WHITE), state.usedTags)
        assertEquals(LayerTag.COLOR, state.cards[0].layers.first().tag, "the card's layers stack in the chips' order")
        state.undo()
        assertEquals(listOf(LayerTag.WHITE, LayerTag.COLOR), state.usedTags, "one drag is one step to undo")
    }

    private companion object {
        const val DRAG_STEPS = 10
        const val DRAG_STEP = 15f

        const val PIXEL_TOLERANCE = 0.01f
    }
}
