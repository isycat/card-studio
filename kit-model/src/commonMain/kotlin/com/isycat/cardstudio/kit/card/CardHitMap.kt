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
    /**
     * One field's place on the card, in card units: its [id], what to call it ([label]), and the box it covers. A field
     * all round the card (its border) covers a ring: the box without its [hole]. Where one box prints several rows of the
     * editor it opens, [rows] says where each is printed.
     */
    class Field(
        val id: String,
        val label: String,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val hole: Box? = null,
        val rows: List<Row> = emptyList(),
    ) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
        val area: Float get() = width * height - (hole?.area ?: 0f)
        val isEmpty: Boolean get() = width <= 0f || height <= 0f

        fun contains(x: Float, y: Float): Boolean = x >= left && x < right && y >= top && y < bottom && hole?.contains(x, y) != true

        /** The row printed at [x], [y] or nearest to it; null for a field that doesn't tell its rows apart. */
        fun rowAt(x: Float, y: Float): String? = rows.minByOrNull { it.box.distanceTo(x, y) }?.id

        /** What an editor opened at [x], [y] is placed by: the field's box, or for a ring its side that is nearest. */
        fun sideAt(x: Float, y: Float): Box {
            val inner = hole ?: return Box(left, top, right, bottom)
            return listOf(
                Box(left, inner.bottom, right, bottom),
                Box(left, top, right, inner.top),
                Box(left, top, inner.left, bottom),
                Box(inner.right, top, right, bottom),
            ).filter { it.area > 0f }.minByOrNull { it.distanceTo(x, y) } ?: Box(left, top, right, bottom)
        }
    }

    /** A box in card units. */
    data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val area: Float get() = (right - left).coerceAtLeast(0f) * (bottom - top).coerceAtLeast(0f)

        fun contains(x: Float, y: Float): Boolean = x >= left && x < right && y >= top && y < bottom

        /** How far [x], [y] is from this box, squared; 0 in it. */
        fun distanceTo(x: Float, y: Float): Float {
            val across = maxOf(left - x, 0f, x - right)
            val down = maxOf(top - y, 0f, y - bottom)
            return across * across + down * down
        }
    }

    /** Where row [id] of a field's editor is printed. */
    class Row(val id: String, val box: Box)

    private val byId = fields.associateBy { it.id }

    /**
     * The field under [x], [y] (in card units): the smallest box there, so a field inside another is found first. What is
     * printed on a ring is found before the ring.
     */
    fun at(x: Float, y: Float): Field? = fields.filter { it.contains(x, y) }.minWithOrNull(compareBy({ it.hole != null }, { it.area }))

    fun of(id: String): Field? = byId[id]

    /** The fields in the order they're read on the card, down it and then across, for stepping from one to the next. */
    val order: List<Field> by lazy { fields.sortedWith(compareBy({ it.top }, { it.left })) }

    /**
     * The field after [id] in reading order, or the one before it when [back]; the one at the end wraps round to the
     * other end. The fields that open one [editor] count as one, at the field named as the editor or else the first of
     * them. Null when no field of [id]'s editor is here, or there is no other.
     */
    fun step(id: String, back: Boolean = false, editor: (String) -> String = { it }, keep: (Field) -> Boolean = { true }): Field? {
        val from = editor(id)
        val stops = order.filter { keep(it) || editor(it.id) == from }.groupBy { editor(it.id) }
            .map { (name, its) -> its.firstOrNull { it.id == name } ?: its.first() }
            .let(::CardHitMap).order
        val at = stops.indexOfFirst { editor(it.id) == from }
        if (at < 0 || stops.size < 2) return null
        return stops[(at + if (back) -1 else 1).mod(stops.size)]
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
