package com.isycat.cardstudio.modules.loader

/** A module there uses the system's clipboard itself, and never asks for the program's. */
internal actual object ProgramClipboard {
    actual val text: String? get() = null
    actual val files: List<String> get() = emptyList()

    actual fun put(text: String?) = Unit

    actual fun put(files: List<String>, text: String?) = Unit
}
