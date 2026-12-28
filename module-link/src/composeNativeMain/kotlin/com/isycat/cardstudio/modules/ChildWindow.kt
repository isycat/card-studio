package com.isycat.cardstudio.modules

/**
 * The window a module draws a document in, inside a window of the program's. The module opens it; the program places it.
 * Each side calls this with the window's id on the system: an X11 `Window`, a Win32 `HWND`.
 */
expect object ChildWindow {
    /** Makes [window], which this side opened and which isn't on the screen yet, a child of [parent] at [place]. */
    fun adopt(window: ULong, parent: Long, place: ViewPlace)

    /** Shows [window] in [parent] at [place]; false where the window is gone, as it is when a parent it was shown in closed. */
    fun place(window: ULong, parent: Long, place: ViewPlace): Boolean

    /** Takes [window] off the screen and out of its parent, which may close then. */
    fun hide(window: ULong)

    /** Gives [window] the keyboard. */
    fun focus(window: ULong)
}
