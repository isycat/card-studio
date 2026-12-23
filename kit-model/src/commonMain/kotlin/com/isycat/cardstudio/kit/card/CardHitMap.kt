package com.isycat.cardstudio.kit.card

/**
 * Where a card's fields sit on the card as it was drawn, in card units: each field's id, as the editor's panels name it
 * (`name`, `hp`, `move:1:text`), and the box it covers. It's what lets the card be edited where it's printed: a click
 * on the preview finds the field under it and opens the same edit its row in the panel makes.
 *
 * A game's renderer builds one while it lays the card out ([Builder]), so only what the design really prints is in it.
 * Boxes may sit inside one another (a move's name inside the move's box); the smallest wins ([at]), so the field a
 * click means is the one it finds.
 */
class CardHitMap(val fields: List<Field>) {
    /** One field's place on the card, in card units: its [id], what to call it ([label]), and the box it covers. */
    class Field(val id: String, val label: String, val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
        val area: Float get() = width * height
        val isEmpty: Boolean get() = width <= 0f || height <= 0f

        fun contains(x: Float, y: Float): Boolean = x >= left && x < right && y >= top && y < bottom
    }

    private val byId = fields.associateBy { it.id }

    /** The field under [x], [y] (in card units): the smallest box there, so a field inside another is found first. */
    fun at(x: Float, y: Float): Field? = fields.filter { it.contains(x, y) }.minByOrNull { it.area }

    fun of(id: String): Field? = byId[id]

    /** The fields in the order they're read on the card, down it and then across, for stepping from one to the next. */
    val order: List<Field> by lazy { fields.sortedWith(compareBy({ it.top }, { it.left })) }

    /**
     * The field after [id] in reading order, or the one before it when [back]; the one at the end wraps round to the
     * other end. Null when [id] isn't here, or is the only field.
     */
    fun step(id: String, back: Boolean = false, keep: (Field) -> Boolean = { true }): Field? {
        val ordered = order.filter { keep(it) || it.id == id }
        val at = ordered.indexOfFirst { it.id == id }
        if (at < 0 || ordered.size < 2) return null
        val next = ordered[(at + if (back) -1 else 1).mod(ordered.size)]
        return next.takeUnless { it.id == id }
    }

    /** Builds a hit map as a card is laid out; boxes that cover nothing are left out. */
    class Builder {
        private val fields = mutableListOf<Field>()

        /** Adds [field], unless its box covers nothing or its id is already here (the first box for a field wins). */
        fun add(field: Field) {
            if (field.isEmpty) return
            if (fields.any { it.id == field.id }) return
            fields += field
        }

        fun build(): CardHitMap = CardHitMap(fields.toList())
    }

    companion object {
        val EMPTY = CardHitMap(emptyList())
    }
}
