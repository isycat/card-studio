package com.isycat.cardstudio.kit.platform

/** A map that's safe to use from several threads at once (on the desktop; the browser has one thread). */
expect class ConcurrentMap<K, V>() {
    operator fun get(key: K): V?

    fun put(key: K, value: V): V?

    /** Puts [value] under [key] unless something's there already; returns what was there, or null. */
    fun putIfAbsent(key: K, value: V): V?

    fun remove(key: K): V?

    fun containsKey(key: K): Boolean

    fun clear()
}

/** What's under [key], or else what [defaultValue] makes, kept unless another thread kept something first. */
inline fun <K, V> ConcurrentMap<K, V>.getOrPut(key: K, defaultValue: () -> V): V =
    get(key) ?: defaultValue().let { made -> putIfAbsent(key, made) ?: made }

operator fun <K, V> ConcurrentMap<K, V>.set(key: K, value: V) {
    put(key, value)
}

/** A set that's safe to use from several threads at once (on the desktop; the browser has one thread). */
expect fun <T> concurrentSet(): MutableSet<T>
