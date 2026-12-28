package com.isycat.cardstudio.modules.entry

import com.isycat.editormodule.host.systemHost
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import toolkit.ui.useDittoFonts
import toolkit.ui.useSymbolFont

internal actual fun readFonts(directory: FilePath, failed: (String, Exception) -> Unit) {
    fun read(file: String): ByteArray = runBlocking { systemHost.files.read(directory.resolve(file)) }

    fun use(file: String, take: () -> Unit) = try {
        take()
    } catch (@Suppress("TooGenericExceptionCaught") problem: Exception) {
        failed(file, problem)
    }
    use(SYMBOLS) { useSymbolFont(read(SYMBOLS)) }
    use(TEXT) { useDittoFonts { read("$TEXT/$it") } }
}

private const val SYMBOLS = "fonts/toolkit-symbols.ttf"
private const val TEXT = "ditto-fonts"

/** The thread the module's interface and documents are on. */
internal expect fun interfaceThread(): kotlinx.coroutines.CoroutineDispatcher
