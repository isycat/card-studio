package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PreviewGesturesTest {
    /** isycat, 2026-10-22, on her phone: the card preview zooms with two fingers, and one finger is left to the preview. */
    @Test
    fun `two fingers zoom and move the card, one finger leaves it be`() = runComposeUiTest {
        val view = PreviewView().apply { card = Size(630f, 880f) }
        setContent {
            Box(Modifier.size(300.dp).testTag("preview").onSizeChanged { view.room = Rect(Offset.Zero, it.toSize()) }.pinchToZoom(view))
        }
        val fitted = view.scale

        onNodeWithTag("preview").performTouchInput { swipe(Offset(100f, 100f), Offset(200f, 200f)) }
        assertTrue(view.fitting, "one finger is the preview's own")
        assertFalse(view.pinched)

        onNodeWithTag("preview").performTouchInput {
            pinch(Offset(140f, 150f), Offset(60f, 150f), Offset(160f, 150f), Offset(240f, 150f))
        }
        assertTrue(view.pinched)
        assertTrue(view.scale > fitted * 2, "spread apart, the card is bigger: ${view.scale} from $fitted")
    }

    /** isycat, 2026-10-22, on her phone: a finger picks and drags on the card as the mouse does, and leaves no hover. */
    @Test
    fun `a finger presses as the mouse's main button does, and only the mouse hovers`() = runComposeUiTest {
        val presses = mutableListOf<Boolean>()
        var hover: Offset? = null
        setContent {
            Box(
                Modifier.size(200.dp).testTag("preview").mouseHover { hover = it }.pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        presses += currentEvent.isPress
                    }
                },
            )
        }
        onNodeWithTag("preview").performTouchInput { swipe(Offset(50f, 50f), Offset(60f, 60f)) }
        assertNull(hover, "a finger doesn't hover")
        onNodeWithTag("preview").performMouseInput {
            moveTo(Offset(30f, 40f))
            press()
            release()
        }
        assertEquals(Offset(30f, 40f), hover)
        assertEquals(listOf(true, true), presses)
    }
}
