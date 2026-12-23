package com.isycat.cardstudio.kit.editor

import com.isycat.cardstudio.kit.platform.Deflate
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CardLinksTest {
    private val card =
        """
        version: 3
        name: Mew
        hp: 70
        art:
        - source: pokemon:mew
        moves:
        - name: Psy Ball
          damage: "30"
        - name: Mind Bend
          damage: "60"
          text: Your opponent's Active Pokémon is now Confused.
        """.trimIndent()

    private val samples =
        listOf(
            ByteArray(0),
            "a".encodeToByteArray(),
            card.encodeToByteArray(),
            "abc".repeat(5000).encodeToByteArray(),
            Random(7).nextBytes(70_000),
        )

    @Test
    fun `deflate reads back what it writes, and what zlib reads`() {
        samples.forEach { data ->
            val packed = Deflate.compress(data)
            assertContentEquals(data, Deflate.decompress(packed))
            val inflater = Inflater(true).apply { setInput(packed) }
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (!inflater.finished()) out.write(buffer, 0, inflater.inflate(buffer))
            assertContentEquals(data, out.toByteArray())
        }
    }

    @Test
    fun `deflate reads what zlib writes, its dynamic codes and stored blocks too`() {
        samples.forEach { data ->
            for (level in listOf(Deflater.NO_COMPRESSION, Deflater.DEFAULT_COMPRESSION, Deflater.BEST_COMPRESSION)) {
                val deflater = Deflater(level, true).apply {
                    setInput(data)
                    finish()
                }
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
                assertContentEquals(data, Deflate.decompress(out.toByteArray()))
            }
        }
    }

    /** a "copy link" for a card, clean and short. */
    @Test
    fun `a link carries the card and its generator, and reads back as them`() {
        val link = CardLinks.link("https://example.web.app/", "com.isycat.cardstudio.ptcg", card)
        assertTrue(link.startsWith("https://example.web.app/#c="))
        assertTrue(link.substringAfter("#c=").all { it.isLetterOrDigit() || it == '-' || it == '_' }, link)
        val raw = "com.isycat.cardstudio.ptcg\n$card".encodeToByteArray()
        assertTrue(Deflate.compress(raw).size < raw.size * 4 / 5, "deflated to ${Deflate.compress(raw).size} of ${raw.size} bytes")
        assertEquals(CardLinks.Linked("com.isycat.cardstudio.ptcg", card), CardLinks.read(link.substringAfter('#')))
        assertEquals(CardLinks.Linked("com.isycat.cardstudio.ptcg", card), CardLinks.read("#" + link.substringAfter('#')))
    }

    @Test
    fun `a page's own fragment isn't a link, and a damaged or newer one says so`() {
        assertNull(CardLinks.read(""))
        assertNull(CardLinks.read("#top"))
        assertEquals("The link is damaged", assertFailsWith<IllegalStateException> { CardLinks.read("#c=AAAA!") }.message)
        assertEquals("The link is damaged", assertFailsWith<IllegalStateException> { CardLinks.read("#c=AQ") }.message)
        val newer = CardLinks.payload("com.isycat.cardstudio.ptcg", card).let { "C" + it.drop(1) }
        assertEquals(
            "The link is from a newer version of cardSTUDIO",
            assertFailsWith<IllegalStateException> {
                CardLinks.read("#c=$newer")
            }.message,
        )
    }
}
