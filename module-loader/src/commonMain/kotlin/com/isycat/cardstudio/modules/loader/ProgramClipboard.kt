package com.isycat.cardstudio.modules.loader

/** The program's clipboard, for a module that has no window to own one. */
internal expect object ProgramClipboard {
    val text: String?
    val files: List<String>

    fun put(text: String?)

    fun put(files: List<String>, text: String?)
}
