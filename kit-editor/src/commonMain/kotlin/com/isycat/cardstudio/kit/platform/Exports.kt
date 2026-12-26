package com.isycat.cardstudio.kit.platform

import kotlinx.coroutines.CoroutineDispatcher

/**
 * A thread of its own called [name], for work that mustn't run on two threads at once (laying out and drawing cards).
 * The browser has one thread, so there it's that one.
 */
expect fun singleThread(name: String): CoroutineDispatcher
