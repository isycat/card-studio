package com.isycat.cardstudio.modules.entry

import androidx.compose.ui.platform.DesktopNativeClipboard
import androidx.compose.ui.platform.systemClipboard
import com.isycat.cardstudio.modules.ProgramService
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

internal actual fun useClipboard(program: ProgramService) {
    systemClipboard = ProgramClipboard(program)
}

/** Compose asks for the clipboard's content at once, so the interface's thread waits for the program, which never waits for it. */
private class ProgramClipboard(private val program: ProgramService) : DesktopNativeClipboard {
    private fun <T> ask(call: suspend ProgramService.() -> T): T? = runBlocking { withTimeoutOrNull(ANSWERS_WITHIN) { program.call() } }

    override fun text(): String? = ask { clipboardText() }

    override fun setText(text: String?) {
        ask { setClipboardText(text) }
    }

    override fun files(): List<String> = ask { clipboardFiles() }.orEmpty()

    override fun setFiles(paths: List<String>) = setFiles(paths, null)

    override fun setFiles(paths: List<String>, text: String?) {
        ask { setClipboardFiles(paths, text) }
    }

    private companion object {
        val ANSWERS_WITHIN = 2.seconds
    }
}
