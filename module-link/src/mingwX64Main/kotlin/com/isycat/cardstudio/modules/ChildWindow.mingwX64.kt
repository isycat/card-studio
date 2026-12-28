@file:OptIn(ExperimentalForeignApi::class)

package com.isycat.cardstudio.modules

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toCPointer
import platform.windows.GWL_STYLE
import platform.windows.GetParent
import platform.windows.GetWindowLongPtrW
import platform.windows.HWND
import platform.windows.IsWindow
import platform.windows.SWP_ASYNCWINDOWPOS
import platform.windows.SWP_FRAMECHANGED
import platform.windows.SWP_NOACTIVATE
import platform.windows.SWP_SHOWWINDOW
import platform.windows.SW_HIDE
import platform.windows.SetFocus
import platform.windows.SetParent
import platform.windows.SetWindowLongPtrW
import platform.windows.SetWindowPos
import platform.windows.ShowWindowAsync
import platform.windows.WS_CHILD
import platform.windows.WS_CLIPCHILDREN
import platform.windows.WS_CLIPSIBLINGS
import platform.windows.WS_OVERLAPPEDWINDOW

actual object ChildWindow {
    private fun handle(window: ULong): HWND? = window.toLong().toCPointer()

    private fun style(window: HWND?): Long = GetWindowLongPtrW(window, GWL_STYLE)

    actual fun adopt(window: ULong, parent: Long, place: ViewPlace) {
        val child = handle(window)
        val framed = WS_OVERLAPPEDWINDOW.toLong()
        val inside = WS_CHILD.toLong() or WS_CLIPSIBLINGS.toLong() or WS_CLIPCHILDREN.toLong()
        SetWindowLongPtrW(child, GWL_STYLE, style(child) and framed.inv() or inside)
        moveInto(child, parent)
        SetWindowPos(child, null, place.x, place.y, place.width, place.height, (SWP_NOACTIVATE or SWP_FRAMECHANGED).toUInt())
    }

    actual fun place(window: ULong, parent: Long, place: ViewPlace): Boolean {
        val child = handle(window)
        if (IsWindow(child) == 0) return false
        if (GetParent(child) != handle(parent.toULong())) moveInto(child, parent)
        // Not waited for: the module may be drawing.
        SetWindowPos(
            child,
            null,
            place.x,
            place.y,
            place.width,
            place.height,
            (SWP_NOACTIVATE or SWP_SHOWWINDOW or SWP_ASYNCWINDOWPOS).toUInt(),
        )
        return true
    }

    private fun moveInto(child: HWND?, parent: Long) {
        val into = handle(parent.toULong())
        // The program draws round its child windows, not over them.
        val style = style(into)
        if (style and WS_CLIPCHILDREN.toLong() == 0L) SetWindowLongPtrW(into, GWL_STYLE, style or WS_CLIPCHILDREN.toLong())
        SetParent(child, into)
    }

    actual fun hide(window: ULong) {
        val child = handle(window)
        ShowWindowAsync(child, SW_HIDE)
        SetParent(child, null)
    }

    actual fun focus(window: ULong) {
        // Only the thread that opened a window can give it the keyboard: the module's.
        SetFocus(handle(window))
    }
}
