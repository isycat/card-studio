package com.isycat.cardstudio.kit.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CodePointsTest {
    private val samples = listOf("", "Pikachu", "🔥 fire", "a\uD83D", "\uDE00b", "été 你好")

    @Test
    fun `code points are what Java counts`() {
        samples.forEach { text ->
            assertEquals(text.codePoints().toArray().toList(), text.codePointList(), text)
            assertEquals(text.codePointCount(0, text.length), text.codePointCount(), text)
        }
    }

    @Test
    fun `a code point is written as Java writes it`() {
        listOf(0x41, 0xE9, 0x4F60, 0x1F525, 0xD83D, 0x10FFFF).forEach { codePoint ->
            assertEquals(String(Character.toChars(codePoint)), codePointString(codePoint))
        }
        assertFailsWith<IllegalArgumentException> { codePointString(0x110000) }
    }
}
