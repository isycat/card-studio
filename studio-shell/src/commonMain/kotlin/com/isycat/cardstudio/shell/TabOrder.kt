package com.isycat.cardstudio.shell

/**
 * The order of the title bar's tabs, by each tab's key: a tab gets its place when it is first listed, after every other,
 * and keeps it until it's moved or closed. A tab can take another's place, as a tool picked on the new tab takes the new
 * tab's. Read and changed on one thread, the UI's.
 */
class TabOrder<K : Any> {
    private val places = mutableMapOf<K, Int>()
    private var next = 0

    /** [tabs] in their order, by [key]: those not listed before after the others, in the order given. Closed ones are forgotten. */
    fun <T> arrange(tabs: List<T>, key: (T) -> K): List<T> {
        val keys = tabs.mapTo(HashSet(), key)
        places.keys.retainAll(keys)
        tabs.forEach { places.getOrPut(key(it)) { next++ } }
        return tabs.sortedBy { places.getValue(key(it)) }
    }

    /** Moves the tab at [from] in [arranged], tabs as [arrange] gave them, to [to]. False when either is outside them. */
    fun <T> move(arranged: List<T>, key: (T) -> K, from: Int, to: Int): Boolean {
        if (from !in arranged.indices || to !in arranged.indices) return false
        val moved = arranged.toMutableList().apply { add(to, removeAt(from)) }
        moved.forEachIndexed { place, tab -> places[key(tab)] = place }
        next = moved.size
        return true
    }

    /** The place of the tab [key], or null when it isn't listed. */
    fun placeOf(key: K): Int? = places[key]

    /** Puts the tab [key] at [place], as one that takes the place of a tab just closed. */
    fun place(key: K, place: Int) {
        places[key] = place
    }
}

/** After the tab at [index] closed, which of the [count] tabs left to show: the one now there, or the last; null with none. */
fun tabBeside(index: Int, count: Int): Int? = if (count == 0) null else index.coerceIn(0, count - 1)
