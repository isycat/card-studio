package com.isycat.cardstudio.kit.platform

/**
 * A map that keeps the [maxSize] entries used last: reading or writing an entry makes it the newest, and the oldest is
 * let go when there are more. Not safe to share between threads by itself (hold a [locked] around it); on the desktop
 * it's a LinkedHashMap in access order.
 */
expect class RecentlyUsed<K, V>(maxSize: Int) {
    operator fun get(key: K): V?

    operator fun set(key: K, value: V)

    fun containsKey(key: K): Boolean

    val size: Int
}

/** What's under [key], or else what [make] makes, kept. */
inline fun <K, V : Any> RecentlyUsed<K, V>.getOrPut(key: K, make: () -> V): V = get(key) ?: make().also { set(key, it) }
