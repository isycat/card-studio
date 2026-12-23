package com.isycat.cardstudio.kit.platform

actual inline fun <T> locked(lock: Any, block: () -> T): T = synchronized(lock, block)
