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
}
