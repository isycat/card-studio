@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.cardstudio.modules

import androidx.compose.ui.platform.x11.Display
import androidx.compose.ui.platform.x11.XDefaultRootWindow
import androidx.compose.ui.platform.x11.XErrorEvent
import androidx.compose.ui.platform.x11.XGetWindowAttributes
import androidx.compose.ui.platform.x11.XMapWindow
import androidx.compose.ui.platform.x11.XMoveResizeWindow
import androidx.compose.ui.platform.x11.XOpenDisplay
import androidx.compose.ui.platform.x11.XReparentWindow
import androidx.compose.ui.platform.x11.XSetErrorHandler
import androidx.compose.ui.platform.x11.XSetInputFocus
import androidx.compose.ui.platform.x11.XSync
import androidx.compose.ui.platform.x11.XUnmapWindow
import androidx.compose.ui.platform.x11.XWindowAttributes
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.invoke
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.staticCFunction

/** On a connection of its own, so either side can call it on any thread. */
actual object ChildWindow {
    private val lock = SynchronizedObject()
    private val windows = HashSet<ULong>()
    private var before: CPointer<CFunction<(CPointer<Display>?, CPointer<XErrorEvent>?) -> Int>>? = null

    private val display: CPointer<Display> by lazy {
        val opened = checkNotNull(XOpenDisplay(null)) { "No X11 display: DISPLAY names none that answers" }
        before = XSetErrorHandler(staticCFunction { display, event -> failed(display, event) })
        opened
    }

    /**
     * The parent can close at any moment, and its children with it. A call that names such a window is an X error, which
     * ends the process unless it is handled. Any other error is left to the handler before this one.
     */
    private fun failed(display: CPointer<Display>?, event: CPointer<XErrorEvent>?): Int {
        val ours = display == this.display || (event != null && event.pointed.resourceid in windows)
        return if (ours) 0 else before?.invoke(display, event) ?: 0
    }

    private inline fun <T> with(window: ULong, work: (CPointer<Display>) -> T): T = synchronized(lock) {
        windows += window
        work(display).also { XSync(display, 0) }
    }

    actual fun adopt(window: ULong, parent: Long, place: ViewPlace) = with(window) { display ->
        XReparentWindow(display, window, parent.toULong(), place.x, place.y)
        XMoveResizeWindow(display, window, place.x, place.y, place.width.convert(), place.height.convert())
        Unit
    }

    actual fun place(window: ULong, parent: Long, place: ViewPlace): Boolean = with(window) { display ->
        val there = memScoped { XGetWindowAttributes(display, window, alloc<XWindowAttributes>().ptr) != 0 }
        if (there) {
            if (parents[window] != parent) XReparentWindow(display, window, parent.toULong(), place.x, place.y)
            parents[window] = parent
            XMoveResizeWindow(display, window, place.x, place.y, place.width.convert(), place.height.convert())
            XMapWindow(display, window)
        }
        there
    }

    /** Where [place] put each window that shows. */
    private val parents = HashMap<ULong, Long>()

    actual fun hide(window: ULong) = with(window) { display ->
        XUnmapWindow(display, window)
        XReparentWindow(display, window, XDefaultRootWindow(display), 0, 0)
        parents -= window
    }

    actual fun focus(window: ULong) = with(window) { display ->
        XSetInputFocus(display, window, REVERT_TO_PARENT, 0u)
        Unit
    }

    /** X11's RevertToParent: the parent has the keyboard once the window is off the screen. */
    private const val REVERT_TO_PARENT = 2
}
