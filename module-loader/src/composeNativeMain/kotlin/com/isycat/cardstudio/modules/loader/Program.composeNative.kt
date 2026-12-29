package com.isycat.cardstudio.modules.loader

import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltGraphPressed
import androidx.compose.ui.input.pointer.DesktopNativeWheel
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.SystemPointerIcon
import androidx.compose.ui.platform.systemClipboard
import androidx.compose.ui.util.DesktopNativeMainThread
import com.isycat.cardstudio.modules.ViewInput
import kotlinx.coroutines.CoroutineDispatcher

internal actual val interfaceThread: CoroutineDispatcher get() = DesktopNativeMainThread.dispatcher

internal actual val KeyEvent.altGraph: Boolean get() = isAltGraphPressed

internal actual fun iconOf(name: String): PointerIcon = SystemPointerIcon(name)

internal actual fun wheelOf(nativeEvent: Any?): ViewInput.Wheel? =
    (nativeEvent as? DesktopNativeWheel)?.let { ViewInput.Wheel(it.scrollAmount, it.byPage, it.precise) }

internal actual object ProgramClipboard {
    actual val text: String? get() = systemClipboard?.text()
    actual val files: List<String> get() = systemClipboard?.files().orEmpty()

    actual fun put(text: String?) {
        systemClipboard?.setText(text)
    }

    actual fun put(files: List<String>, text: String?) {
        systemClipboard?.setFiles(files, text)
    }
}
