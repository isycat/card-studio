package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.sp
import com.isycat.cardstudio.kit.ui.TestIcons.icons
import com.isycat.cardstudio.kit.ui.TestIcons.markup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IconLayoutTest {
    private val text = "Pay [P][C] now"

    private fun layout(text: String, selection: TextRange?) = IconLayout(text, selection, icons, markup::parse)

    @Test
    fun `tokens show as one blank each while the caret is elsewhere, the rest of them invisible`() {
        val layout = layout(text, TextRange(0))
        assertEquals(listOf("P", "C"), layout.shown.map { it.token.name })
        val shown = layout.annotated(18.sp, Color.Red).text
        assertEquals("Pay $blank$blank now", shown)
        assertEquals(text.length, shown.length)
    }

    @Test
    fun `the token holding the caret shows as text`() {
        val layout = layout(text, TextRange(text.indexOf("[P]") + 2))
        assertEquals(listOf("P"), layout.editing.map { it.name })
        assertEquals(listOf("C"), layout.shown.map { it.token.name })
        assertEquals("Pay [P]$blank now", layout.annotated(18.sp, Color.Red).text)
    }

    @Test
    fun `a caret just outside a token leaves it an icon, and an unknown token is text`() {
        assertTrue(layout(text, TextRange(text.indexOf("[P]"))).editing.isEmpty())
        assertEquals("[bla] ", layout("[bla] ", null).annotated(18.sp, Color.Red).text)
    }

    @Test
    fun `offsets map to the shown text and back, leaving an icon by its end`() {
        val mapping = layout(text, null).offsetMapping
        for (o in listOf(0, 4, 7, 10, text.length)) {
            assertEquals(o, mapping.originalToTransformed(o))
            assertEquals(o, mapping.transformedToOriginal(o))
        }
        // Inside [P], which shows as its icon: after it.
        assertEquals(7, mapping.originalToTransformed(5))
        assertEquals(7, mapping.transformedToOriginal(6))
    }

    private val blank = "${IconLayout.ICON_CHAR}${IconLayout.FILLER}${IconLayout.FILLER}"
}
