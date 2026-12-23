package com.isycat.cardstudio.kit.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IconMarkupTest {
    private val markup = IconMarkup(":-_ .+/")
    private val withArguments = IconMarkup(":-_ .+", readsArgument = true)

    @Test
    fun `splits text and tokens with their ranges`() {
        assertEquals(
            listOf(
                MarkupText("Attach a ", 0..8),
                MarkupToken("P", 9..11),
                MarkupText(" Energy, ", 12..20),
                MarkupToken("type", 21..34, argument = "psychic"),
                MarkupText(" too", 35..38),
            ),
            withArguments.parse("Attach a [P] Energy, [type:psychic] too"),
        )
    }

    @Test
    fun `without arguments a colon is part of the name`() {
        assertEquals(listOf("type:psychic"), markup.tokens("[type:psychic]").map { it.name })
        assertEquals(listOf("[type:psychic]"), withArguments.tokens("[type:psychic]").map { it.source })
    }

    @Test
    fun `a token's inner range is what's between its brackets`() {
        val token = markup.tokens("Mega Lucario [mega-ex]").single()
        assertEquals("mega-ex", "Mega Lucario [mega-ex]".substring(token.inner.first, token.inner.last + 1))
    }

    @Test
    fun `escaped and unclosed brackets are plain text`() {
        assertEquals("[P] and [ open", markup.plainText("\\[P\\] and [ open"))
        assertEquals(emptyList(), markup.tokens("[] [ ] [a\nb] [a*b]"))
    }

    @Test
    fun `escape makes any text read back as itself`() {
        val text = "50% [odd] \\ {text}"
        assertEquals(text, markup.plainText(markup.escape(text)))
    }

    @Test
    fun `the caret is inside a token only between its brackets`() {
        val text = "a [P] b"
        assertNull(markup.tokenAround(text, 2))
        assertEquals("P", markup.tokenAround(text, 3)?.name)
        assertEquals("P", markup.tokenAround(text, 4)?.name)
        assertNull(markup.tokenAround(text, 5))
    }

    @Test
    fun `curly brackets make tokens too, and only close their own kind`() {
        val tokens = markup.tokens("{2/U}{T}: add [g]")
        assertEquals(listOf("2/U", "T", "g"), tokens.map { it.name })
        assertEquals(listOf(true, true, false), tokens.map { it.curly })
        assertEquals(listOf("{2/U}", "{T}", "[g]"), tokens.map { it.source })
        assertEquals(emptyList(), markup.tokens("{P] [P}"))
    }
}
