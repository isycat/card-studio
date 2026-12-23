package com.isycat.cardstudio.kit.platform

actual class RecentlyUsed<K, V> actual constructor(private val maxSize: Int) {
    private val values =
        object : LinkedHashMap<K, V>(INITIAL_CAPACITY, LOAD_FACTOR, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>): Boolean = size > maxSize
        }

    actual operator fun get(key: K): V? = values[key]

    actual operator fun set(key: K, value: V) {
        values[key] = value
    }

    actual fun containsKey(key: K): Boolean = values.containsKey(key)

    actual val size: Int get() = values.size

    private companion object {
        const val INITIAL_CAPACITY = 16
        const val LOAD_FACTOR = 0.75f
    }
}
