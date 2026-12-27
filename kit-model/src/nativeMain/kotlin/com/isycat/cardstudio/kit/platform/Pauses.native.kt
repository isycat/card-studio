package com.isycat.cardstudio.kit.platform

actual val oneThread: Boolean get() = false

actual suspend fun pause() = Unit
