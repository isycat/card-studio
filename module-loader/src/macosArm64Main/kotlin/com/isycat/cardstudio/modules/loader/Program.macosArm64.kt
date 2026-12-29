package com.isycat.cardstudio.modules.loader

import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.pointer.PointerIcon
import com.isycat.cardstudio.modules.ViewInput
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

internal actual val interfaceThread: CoroutineDispatcher get() = Dispatchers.Main

/** Option types characters there, and is no Alt Graph. */
internal actual val KeyEvent.altGraph: Boolean get() = false

internal actual fun iconOf(name: String): PointerIcon = when (name) {
    "text" -> PointerIcon.Text
    "pointer" -> PointerIcon.Hand
    "crosshair" -> PointerIcon.Crosshair
    else -> PointerIcon.Default
}

internal actual fun wheelOf(nativeEvent: Any?): ViewInput.Wheel? = null
