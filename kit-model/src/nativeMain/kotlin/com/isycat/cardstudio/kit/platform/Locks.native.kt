package com.isycat.cardstudio.kit.platform

import kotlinx.atomicfu.locks.ReentrantLock
import kotlinx.atomicfu.locks.reentrantLock
import kotlinx.atomicfu.locks.withLock

/** The one lock every [locked] block takes. A Kotlin/Native object has no lock of its own, as a Java object has. */
@PublishedApi
internal val everyLock: ReentrantLock = reentrantLock()

actual inline fun <T> locked(lock: Any, block: () -> T): T = everyLock.withLock(block)
