package com.isycat.cardstudio.kit.platform

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors

actual val ioDispatcher: CoroutineDispatcher get() = Dispatchers.IO

actual fun singleThread(name: String): CoroutineDispatcher =
    Executors.newSingleThreadExecutor { Thread(it, name).apply { isDaemon = true } }.asCoroutineDispatcher()

// The JVM only runs the tests, which paste no pictures.
internal actual fun clipboardPicture(): ByteArray? = null
