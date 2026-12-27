package com.isycat.cardstudio.kit.editor

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import com.isycat.cardstudio.kit.testing.useComposeGraphics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class DrawnLayerTest {
    @BeforeTest
    fun graphics() = useComposeGraphics()

    // The top left pixel red, half see-through.
    private fun layer(width: Int, height: Int) = DrawnLayer("Color", width, height, Dispatchers.Default) {
        ImageBitmap(width, height).also { Canvas(it).drawRect(Rect(0f, 0f, 1f, 1f), Paint().apply { color = Color(0x80FF0000) }) }
    }

    @Test
    fun `a layer's pixels are red, green, blue and alpha from the top, the colours not multiplied`() {
        val pixels = runBlocking { layer(2, 4).pixels() }
        assertEquals(2 * 4 * 4, pixels.size)
        assertContentEquals(byteArrayOf(-1, 0, 0, -128), pixels.copyOf(4))
    }

    @Test
    fun `a card printed on its side is turned a quarter clockwise to stand upright`() {
        val layer = layer(4, 2)
        assertEquals(2 to 4, layer.widthPx to layer.heightPx)
        val pixels = runBlocking { layer.pixels() }
        assertContentEquals(byteArrayOf(-1, 0, 0, -128), pixels.copyOfRange(4, 8), "the top right")
        assertEquals(2, pixels.count { it != 0.toByte() }, "and nothing else")
    }
}
