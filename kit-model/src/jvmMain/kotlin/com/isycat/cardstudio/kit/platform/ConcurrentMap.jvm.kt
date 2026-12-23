package com.isycat.cardstudio.kit.platform

import java.util.concurrent.ConcurrentHashMap

actual typealias ConcurrentMap<K, V> = ConcurrentHashMap<K, V>

actual fun <T> concurrentSet(): MutableSet<T> = ConcurrentHashMap.newKeySet()
