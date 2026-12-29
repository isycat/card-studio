@file:OptIn(ObsoleteWorkersApi::class)

package com.isycat.cardstudio.modules.entry

import androidx.compose.ui.input.pointer.DesktopNativeWheel
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.SystemPointerIcon
import androidx.compose.ui.util.DesktopNativeMainThread
import com.isycat.cardstudio.modules.ViewInput
import kotlinx.coroutines.CoroutineDispatcher
import kotlin.native.concurrent.ObsoleteWorkersApi
import kotlin.native.concurrent.Worker

/** A thread of the module's own: the program's own event loop knows nothing of the module's Compose. */
internal actual fun interfaceThread(): CoroutineDispatcher {
    val thread = Worker.start(name = "module interface")
    DesktopNativeMainThread.wake = { thread.executeAfter { } }
    thread.executeAfter {
        while (true) {
            DesktopNativeMainThread.runs()
            if (!DesktopNativeMainThread.hasWork) thread.park(-1, process = true)
        }
    }
    return DesktopNativeMainThread.dispatcher
}

internal actual fun nameOf(icon: PointerIcon): String = (icon as? SystemPointerIcon)?.name ?: "default"

internal actual fun nativeWheel(wheel: ViewInput.Wheel): Any? = DesktopNativeWheel(wheel.lines, wheel.byPage, wheel.precise)
