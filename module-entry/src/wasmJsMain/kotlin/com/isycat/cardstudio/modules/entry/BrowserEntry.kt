@file:Suppress("UnusedParameter") // The page's own code reads them.
@file:OptIn(ExperimentalWasmJsInterop::class)

package com.isycat.cardstudio.modules.entry

import com.isycat.cardstudio.modules.Link
import com.isycat.cardstudio.modules.ProgramService
import com.isycat.editormodule.extension.EditorExtension
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.khronos.webgl.Int8Array
import toolkit.files.FilePath
import toolkit.files.Preferences
import toolkit.ui.WebBytes

/**
 * Starts the module that [extension] makes, in the page of the program that loaded it. A module's own wasm program calls
 * it from its main:
 *
 *     fun main() = openModule { PokemonModule() }
 *
 * [extra] offers the program more services than the module's documents.
 */
fun openModule(extra: (Link) -> Unit = {}, extension: () -> EditorExtension) {
    val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    lateinit var program: JsAny
    val link = Link(scope) { say(program, WebBytes.toPage(it)) }
    program = connect { link.received(WebBytes.toKotlin(it)) }
    serve(link, scope, extension(), extra)
}

/** Gives the program [take], which takes its messages; the function that takes the module's. */
private fun connect(take: (Int8Array) -> Unit): JsAny = js("globalThis.dittoModule(take)")

private fun say(program: JsAny, message: Int8Array): Unit = js("program(message)")

internal actual fun preferencesAt(place: String): Preferences = Preferences(place)

/** A page's program has no directory. */
internal actual fun readFonts(directory: FilePath, failed: (String, Exception) -> Unit) = Unit

/** Compose uses the page's itself. */
internal actual fun useClipboard(program: ProgramService) = Unit
