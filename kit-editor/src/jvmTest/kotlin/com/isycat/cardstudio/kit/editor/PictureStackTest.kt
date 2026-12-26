package com.isycat.cardstudio.kit.editor

import com.isycat.cardstudio.kit.ui.PictureColour
import com.isycat.cardstudio.kit.ui.PicturePlace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PictureStackTest {
    private data class Layer(
        val source: String,
        val place: PicturePlace = PicturePlace(1.0, 0.0, 0.0, 0.0, 1.0, false),
        val hue: Double = 0.0,
    )

    private data class Card(val art: List<Layer>)

    private object Stack : PictureStack<Card, Layer>() {
        override fun layers(card: Card) = card.art

        override fun withLayers(card: Card, layers: List<Layer>) = card.copy(art = layers)

        override fun new(source: String) = Layer(source)

        override fun sourceOf(layer: Layer) = layer.source

        override fun withSource(layer: Layer, source: String) = layer.copy(source = source)

        override fun placeOf(layer: Layer) = layer.place

        override fun placed(layer: Layer, place: PicturePlace) = layer.copy(place = place)

        override fun colourOf(layer: Layer) = PictureColour(hue = layer.hue)

        override fun coloured(layer: Layer, colour: PictureColour) = layer.copy(hue = colour.hue)
    }

    /** the card plugins' picture lists are the kit's. */
    @Test
    fun `the stack operations work on the card's list of pictures`() {
        var card = Stack.added(Card(emptyList()), listOf("a", "b", "c"))
        assertEquals(3, Stack.count(card))
        assertEquals(listOf("a", "b", "c"), card.art.map { it.source })

        card = Stack.moved(card, 0, 2)
        assertEquals(listOf("b", "c", "a"), card.art.map { it.source })
        card = Stack.removed(card, 1)
        assertEquals(listOf("b", "a"), card.art.map { it.source })

        val place = PicturePlace(2.0, 0.1, 0.2, 15.0, 0.5, true)
        card = Stack.placed(Stack.withSource(card, 1, "z"), 1, place)
        assertEquals(Layer("z", place), card.art[1])
        assertEquals(place, Stack.placeOf(card, 1))
        assertNull(Stack.placeOf(card, 5))
        assertEquals("z", Stack.sourceOf(card, 1))
        assertNull(Stack.sourceOf(card, 5))
        assertEquals(Layer("b"), card.art[0], "only the picture asked for changes")
    }
}
