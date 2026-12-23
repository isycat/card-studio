package com.isycat.cardstudio.kit.platform

actual class ConcurrentMap<K, V> actual constructor() {
    private val map = LinkedHashMap<K, V>()

    actual operator fun get(key: K): V? = map[key]

    actual fun put(key: K, value: V): V? = map.put(key, value)

    actual fun putIfAbsent(key: K, value: V): V? = map[key] ?: run {
        map[key] = value
        null
    }

    actual fun remove(key: K): V? = map.remove(key)

    actual fun containsKey(key: K): Boolean = map.containsKey(key)

    actual fun clear() = map.clear()
}

actual fun <T> concurrentSet(): MutableSet<T> = LinkedHashSet()
