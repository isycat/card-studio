package com.isycat.cardstudio.modules.entry

import com.isycat.editormodule.host.systemHost
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import toolkit.files.programDirectory
import toolkit.ui.useDittoFonts
import toolkit.ui.useSymbolFont

/** Has the module draw in the program's fonts, from beside the program, where the editor host reads them too. */
internal fun readFonts() {
    val beside = programDirectory() ?: return
    fun read(path: FilePath): ByteArray = runBlocking { systemHost.files.read(path) }
    // The system's fonts are drawn for what isn't there.
    runCatching { useSymbolFont(read(beside.resolve("fonts/toolkit-symbols.ttf"))) }
    runCatching { useDittoFonts { read(beside.resolve("ditto-fonts/$it")) } }
}

/** The thread the module's interface and documents are on. */
internal expect fun interfaceThread(): kotlinx.coroutines.CoroutineDispatcher
