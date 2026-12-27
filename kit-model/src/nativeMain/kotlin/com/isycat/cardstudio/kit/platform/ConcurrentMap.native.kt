package com.isycat.cardstudio.kit.platform

import kotlinx.atomicfu.locks.reentrantLock
import kotlinx.atomicfu.locks.withLock

actual class ConcurrentMap<K, V> actual constructor() {
    private val lock = reentrantLock()
    private val map = HashMap<K, V>()

    actual operator fun get(key: K): V? = lock.withLock { map[key] }

    actual fun put(key: K, value: V): V? = lock.withLock { map.put(key, value) }

    actual fun putIfAbsent(key: K, value: V): V? = lock.withLock {
        map[key] ?: run {
            map[key] = value
            null
        }
    }

    actual fun remove(key: K): V? = lock.withLock { map.remove(key) }

    actual fun containsKey(key: K): Boolean = lock.withLock { map.containsKey(key) }

    actual fun clear() = lock.withLock { map.clear() }
}

actual fun <T> concurrentSet(): MutableSet<T> = LockedSet()

private class LockedSet<T> : AbstractMutableSet<T>() {
    private val lock = reentrantLock()
    private val items = LinkedHashSet<T>()

    override val size: Int get() = lock.withLock { items.size }

    override fun add(element: T): Boolean = lock.withLock { items.add(element) }

    override fun remove(element: T): Boolean = lock.withLock { items.remove(element) }

    override fun contains(element: T): Boolean = lock.withLock { element in items }

    override fun clear() = lock.withLock { items.clear() }

    /** Goes through the items as they are now; what other threads add or remove meanwhile doesn't show. */
    override fun iterator(): MutableIterator<T> = object : MutableIterator<T> {
        private val each = lock.withLock { items.toList() }.iterator()
        private var last: T? = null

        override fun hasNext(): Boolean = each.hasNext()

        override fun next(): T = each.next().also { last = it }

        override fun remove() {
            @Suppress("UNCHECKED_CAST")
            remove(last as T)
        }
    }
}
