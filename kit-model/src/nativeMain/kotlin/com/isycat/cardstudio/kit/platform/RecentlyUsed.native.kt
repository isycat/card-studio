package com.isycat.cardstudio.kit.platform

actual class RecentlyUsed<K, V> actual constructor(private val maxSize: Int) {
    private val values = LinkedHashMap<K, V>()

    actual operator fun get(key: K): V? {
        if (!values.containsKey(key)) return null
        // Taken out and put back, so the newest is last and the oldest first.
        val value = values.remove(key)
        @Suppress("UNCHECKED_CAST")
        values[key] = value as V
        return value
    }

    actual operator fun set(key: K, value: V) {
        values.remove(key)
        values[key] = value
        if (values.size > maxSize) values.remove(values.keys.first())
    }

    actual fun containsKey(key: K): Boolean = values.containsKey(key)

    actual val size: Int get() = values.size
}
