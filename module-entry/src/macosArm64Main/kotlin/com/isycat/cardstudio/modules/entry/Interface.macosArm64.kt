package com.isycat.cardstudio.modules.entry

import androidx.compose.ui.input.pointer.PointerIcon
import com.isycat.cardstudio.modules.ProgramService
import com.isycat.cardstudio.modules.ViewInput
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** The program's own main thread: macOS runs an interface on no other. */
internal actual fun interfaceThread(): CoroutineDispatcher = Dispatchers.Main

internal actual fun nameOf(icon: PointerIcon): String = when (icon) {
    PointerIcon.Text -> "text"
    PointerIcon.Hand -> "pointer"
    PointerIcon.Crosshair -> "crosshair"
    else -> "default"
}

internal actual fun nativeWheel(wheel: ViewInput.Wheel): Any? = null

/** Compose uses the system's itself: it belongs to no window. */
internal actual fun useClipboard(program: ProgramService) = Unit
