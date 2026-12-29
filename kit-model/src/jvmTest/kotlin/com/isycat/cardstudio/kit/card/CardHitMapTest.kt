package com.isycat.cardstudio.kit.card

import com.isycat.cardstudio.kit.card.CardHitMap.Field
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CardHitMapTest {
    private val map =
        CardHitMap.Builder().apply {
            add(Field("name", "Name", 40f, 30f, 400f, 80f))
            add(Field("hp", "HP", 500f, 30f, 600f, 80f))
            add(Field("move:0", "Move 1", 40f, 500f, 700f, 600f))
            add(Field("move:0:name", "Move 1 name", 100f, 505f, 300f, 540f))
            add(Field("flavor", "Flavour text", 40f, 800f, 700f, 900f))
            add(Field("nothing", "Nothing", 10f, 10f, 10f, 40f))
        }.build()

    @Test
    fun `a field's box is found by what's under a point, the smallest first`() {
        assertEquals("name", map.at(50f, 40f)?.id)
        assertEquals("move:0:name", map.at(150f, 520f)?.id, "the name sits inside the move's own box")
        assertEquals("move:0", map.at(600f, 520f)?.id)
        assertNull(map.at(50f, 300f), "nothing is printed between them")
    }

    @Test
    fun `a box that covers nothing isn't a field, and a field is listed once`() {
        assertNull(map.of("nothing"))
        val twice = CardHitMap.Builder().apply {
            add(Field("name", "Name", 0f, 0f, 10f, 10f))
            add(Field("name", "Name again", 0f, 0f, 99f, 99f))
        }.build()
        assertEquals(listOf(10f), twice.fields.map { it.right }, "the first box for a field wins")
    }

    @Test
    fun `stepping goes down the card and then across, and wraps round at the end`() {
        val order = map.order.map { it.id }
        assertEquals(listOf("name", "hp", "move:0", "move:0:name", "flavor"), order)
        assertEquals("hp", map.step("name")?.id)
        assertEquals("name", map.step("hp", back = true)?.id)
        assertEquals("name", map.step("flavor")?.id, "the last field steps round to the first")
        assertEquals("flavor", map.step("name", back = true)?.id)
    }

    @Test
    fun `stepping passes by the fields that aren't kept, and stays put when there's nowhere to go`() {
        assertEquals("flavor", map.step("hp") { it.id == "flavor" }?.id)
        assertNull(map.step("hp") { false }, "nowhere else to go")
        assertNull(map.step("nowhere"), "a field that isn't here")
    }

    @Test
    fun `a field knows its size, and what it covers`() {
        val name = map.of("name")!!
        assertEquals(360f, name.width)
        assertEquals(50f, name.height)
        assertTrue(name.contains(40f, 30f))
        assertTrue(!name.contains(400f, 30f), "the far edge is the next field's")
    }

    /** A border 5 deep round a card of 100 x 140, with a line printed on its foot. */
    private val bordered = CardHitMap(
        listOf(
            CardHitMap.Field("border", "Border", 0f, 0f, 100f, 140f, hole = CardHitMap.Box(5f, 5f, 95f, 135f)),
            CardHitMap.Field("copyright", "Copyright", 20f, 136f, 80f, 139f),
        ),
    )

    @Test
    fun `a ring is found on each side, not in its hole, nor where a field is printed on it`() {
        for ((x, y) in listOf(2f to 70f, 98f to 70f, 50f to 2f, 10f to 138f)) assertEquals("border", bordered.at(x, y)?.id, "$x, $y")
        assertNull(bordered.at(50f, 70f))
        assertEquals("copyright", bordered.at(50f, 137f)?.id)
        assertEquals(CardHitMap.Box(0f, 135f, 100f, 140f), bordered.of("border")!!.sideAt(50f, 138f))
        assertEquals(CardHitMap.Box(95f, 0f, 100f, 140f), bordered.of("border")!!.sideAt(98f, 70f))
    }

    @Test
    fun `fields of one editor are one stop, at the field named as the editor`() {
        val map = CardHitMap(
            listOf(
                CardHitMap.Field("hp", "HP", 80f, 0f, 90f, 10f),
                CardHitMap.Field("name:prefix", "Prefix", 0f, 1f, 10f, 10f),
                CardHitMap.Field("name", "Name", 12f, 2f, 40f, 10f),
                CardHitMap.Field("text", "Text", 0f, 20f, 90f, 40f),
            ),
        )
        val editor = { id: String -> id.substringBefore(':') }
        assertEquals("name", map.step("hp", editor = editor)?.id)
        for (part in listOf("name", "name:prefix", "name:suffix")) {
            assertEquals("text", map.step(part, editor = editor)?.id, part)
            assertEquals("hp", map.step(part, back = true, editor = editor)?.id, part)
        }
        assertEquals("name", map.step("text", back = true, editor = editor)?.id)
    }

    @Test
    fun `a click finds the row printed nearest to it`() {
        val rows = listOf(
            CardHitMap.Row("set", CardHitMap.Box(0f, 0f, 10f, 5f)),
            CardHitMap.Row("artist", CardHitMap.Box(20f, 0f, 40f, 5f)),
        )
        val field = CardHitMap.Field("info", "Info", 0f, 0f, 40f, 5f, rows = rows)
        assertEquals("set", field.rowAt(11f, 2f))
        assertEquals("artist", field.rowAt(30f, 2f))
        assertNull(CardHitMap.Field("info", "Info", 0f, 0f, 40f, 5f).rowAt(1f, 1f))
    }
}
