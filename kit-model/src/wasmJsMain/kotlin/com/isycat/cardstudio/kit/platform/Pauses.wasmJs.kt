package com.isycat.cardstudio.kit.platform

import kotlinx.coroutines.delay

actual val oneThread: Boolean get() = true

// A timer's callback is a task of its own; a yield is run in the same one.
actual suspend fun pause() {
    delay(1)
    PageWork.giveWay()
}
