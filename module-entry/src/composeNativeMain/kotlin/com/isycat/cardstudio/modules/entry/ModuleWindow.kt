@file:OptIn(ObsoleteWorkersApi::class)

package com.isycat.cardstudio.modules.entry

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.DesktopNativeMainThread
import androidx.compose.ui.window.NativeWindow
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.atNextRefresh
import androidx.compose.ui.window.renderWindows
import androidx.compose.ui.window.runWindows
import androidx.compose.ui.window.windowFrames
import com.isycat.cardstudio.modules.ChildWindow
import com.isycat.cardstudio.modules.ViewPlace
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.native.concurrent.ObsoleteWorkersApi
import kotlin.native.concurrent.Worker
import kotlin.time.Duration.Companion.milliseconds

/** A thread of the module's own: the program's own event loop knows nothing of the module's Compose. */
internal actual fun interfaceThread(): CoroutineDispatcher {
    val thread = Worker.start(name = "module interface")
    thread.executeAfter { runInterface(thread) }
    return DesktopNativeMainThread.dispatcher
}

/** Runs the queued work, and the windows' events and frames while there is a window, until the program ends. */
private fun runInterface(thread: Worker) {
    while (true) {
        // Compose wakes only its own wait for events, which it sets up with the first window and has while there is one.
        val compose = DesktopNativeMainThread.wake
        DesktopNativeMainThread.wake = {
            compose()
            thread.executeAfter { }
        }
        while (!hasWindow) {
            DesktopNativeMainThread.runs()
            if (!hasWindow && !DesktopNativeMainThread.hasWork) thread.park(-1, process = true)
        }
        runWindows()
        hasWindow = false
    }
}

private var hasWindow = false

/** Windows whose document closed, kept for the next one: a window takes a while to open. */
private val spare = ArrayList<ModuleWindow>()

internal actual fun moduleView(parent: Long, place: ViewPlace, content: @Composable () -> Unit): ModuleView {
    while (true) {
        val window = spare.removeLastOrNull() ?: break
        if (window.shows(parent, place, content)) return window
        window.lost()
    }
    return ModuleWindow(parent, place, content)
}

/** A window of the module's inside one of the program's, which places it. */
private class ModuleWindow(parent: Long, place: ViewPlace, content: @Composable () -> Unit) : ModuleView {
    private var content: (@Composable () -> Unit)? by mutableStateOf(content)
    private lateinit var window: NativeWindow

    init {
        pacesFrames()
        // Composed before the system shows it: it is the program's child from the first moment it is seen.
        Window(size = DpSize(place.width.dp, place.height.dp), onCloseRequest = {}) {
            remember(window) {
                this@ModuleWindow.window = window
                ChildWindow.adopt(window.id, parent, place)
            }
            this@ModuleWindow.content?.invoke()
        }
        hasWindow = true
    }

    override val id: Long get() = window.id.toLong()

    fun shows(parent: Long, place: ViewPlace, content: @Composable () -> Unit): Boolean {
        this.content = content
        return ChildWindow.place(window.id, parent, place)
    }

    override fun focus() = ChildWindow.focus(window.id)

    override fun close() {
        content = null
        ChildWindow.hide(window.id)
        spare += this
    }

    override fun lost() = window.close()
}

/** Draws the windows at the screen's refreshes, where the system tells them, and otherwise 60 times a second. */
private fun pacesFrames() {
    if (windowFrames != null) return
    var asked = false
    fun draw() {
        asked = false
        renderWindows()
    }
    windowFrames = {
        if (!asked) {
            asked = true
            if (!atNextRefresh(::draw)) {
                CoroutineScope(DesktopNativeMainThread.dispatcher).launch {
                    delay(FRAME)
                    draw()
                }
            }
        }
    }
}

private val FRAME = 16.milliseconds
