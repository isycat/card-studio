package com.isycat.cardstudio.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.core.CardSize
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.Units
import com.isycat.cardstudio.io.Dialogs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** "add a measure feature ... it must snap to points etc. for perfect measurement and show px and mm". */
@OptIn(ExperimentalTestApi::class)
class MeasureTest {
    private val card = Rect(Offset(100f, 200f), Size(2857f, 4000f))
    private val targets = SnapTargets(listOf(Rect(Offset.Zero, Size(9921f, 14031f)), card))

    @Test
    fun `an end near a corner lands exactly on it`() {
        assertEquals(card.topRight, targets.snap(card.topRight + Offset(6f, -4f), reach = 10f))
    }

    @Test
    fun `an end near an edge but no point lines up with the edge`() {
        assertEquals(Offset(card.left, 1234f), targets.snap(Offset(card.left + 7f, 1233.6f), reach = 10f))
    }

    @Test
    fun `an end near nothing lands on a whole pixel`() {
        assertEquals(Offset(5000f, 7001f), targets.snap(Offset(5000.3f, 7000.6f), reach = 10f))
    }

    @Test
    fun `a measurement reads in mm and px, with its sides when it runs at an angle`() {
        assertEquals(listOf("89.90 mm · 4000 px"), describeMeasurement(Offset(0f, 0f), Offset(0f, 4000f)))
        val angled = describeMeasurement(Offset(0f, 0f), Offset(3000f, 4000f))
        assertEquals("${"%.2f".format(Units.pxToMm(5000.0))} mm · 5000 px", angled[0])
        assertEquals(3, angled.size)
    }

    @Test
    fun `dragging with the tape measures between snapped points without touching the cards`() =
        runSkikoComposeUiTest(Size(1400f, 900f), Density(1f)) {
            val state = AppState()
            val dialogs = Dialogs(PreferencesConfig(File(Files.createTempDirectory("measure").toFile(), "p.properties"))) { null }
            val actions = testActions(state, dialogs, CoroutineScope(Dispatchers.Unconfined))
            val view = actions.view
            state.addCards(listOf(image(), image()))
            setContent { CardStudioTheme { SheetScreen(actions) } }
            waitForIdle()
            onNodeWithTag("measure").performClick()
            waitForIdle()

            val layout = state.layout!!
            val first = layout.placements[0]
            val second = layout.placements[1]
            val from = Offset(first.xPx + CardSize.REFERENCE.widthPx.toFloat(), first.yPx.toFloat())
            val to = Offset(second.xPx.toFloat(), second.yPx.toFloat())
            val origin = view.origin
            onNodeWithTag("sheet").performMouseInput {
                moveTo(view.toScreen(from) + Offset(3f, 2f))
                press()
                moveTo(view.toScreen(to) + Offset(-2f, 3f))
                release()
            }
            waitForIdle()

            assertEquals(from, view.measure.start)
            assertEquals(to, view.measure.end)
            assertEquals(origin, view.origin, "measuring doesn't pan")
            assertTrue(state.selected.isEmpty(), "measuring doesn't select")
            assertEquals(listOf(0, 1), layout.placements.map { it.cardIndex }, "measuring doesn't move cards")
        }

    private fun image() = LayerImage(
        ImageSource.Pasted(),
        BufferedImage(CardSize.REFERENCE.widthPx, CardSize.REFERENCE.heightPx, BufferedImage.TYPE_INT_ARGB),
    )
}
