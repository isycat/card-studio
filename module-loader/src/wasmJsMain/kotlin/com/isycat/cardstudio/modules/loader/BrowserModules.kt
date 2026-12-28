@file:Suppress("UnusedParameter") // The page's own code reads them.
@file:OptIn(ExperimentalWasmJsInterop::class)

package com.isycat.cardstudio.modules.loader

import com.isycat.cardstudio.modules.Link
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.khronos.webgl.Int8Array
import toolkit.files.Preferences
import toolkit.ui.WebBytes
import kotlin.time.Duration.Companion.seconds

/**
 * The modules whose scripts are at [addresses], in the page: each a wasm program of its own (`modules/ptcg/module.js`),
 * whose other files lie beside it. The program asks for them before it shows. One that does not load is left out, and
 * [failed] hears which and why.
 *
 * A module's documents show in an element over the program's canvas. For its popups and dialogs to show over them, the
 * program provides LocalPopupPlaces round its BrowserEditor.
 */
suspend fun loadModules(addresses: List<String>, failed: (String, Exception) -> Unit): List<LoadedModule> =
    addresses.mapNotNull { address ->
        try {
            withTimeout(ANSWERS_WITHIN) { loadModule(address) }
        } catch (slow: TimeoutCancellationException) {
            failed(address, IllegalStateException("it did not answer", slow))
            null
        } catch (@Suppress("TooGenericExceptionCaught") problem: Exception) {
            failed(address, problem)
            null
        }
    }

/** The module whose script is at [address]. One is loaded at a time. */
suspend fun loadModule(address: String): LoadedModule {
    val module = CompletableDeferred<JsAny>()
    lateinit var send: JsAny
    val link = Link(CoroutineScope(Dispatchers.Main + SupervisorJob())) { say(send, WebBytes.toPage(it)) }
    run(address, { link.received(WebBytes.toKotlin(it)) }, module::complete) {
        module.completeExceptionally(IllegalArgumentException("$address did not load"))
    }
    send = module.await()
    return LoadedModule.of(link)
}

/** Runs the script at [address]. Its module calls `dittoModule` with what takes its messages, and gets [receive] for its own. */
private fun run(address: String, receive: (Int8Array) -> Unit, loaded: (JsAny) -> Unit, failed: () -> Unit): Unit = js(
    """{
    const script = document.createElement('script');
    globalThis.dittoModule = (take) => {
        delete globalThis.dittoModule;
        loaded(take);
        return receive;
    };
    script.onerror = () => failed();
    script.src = address;
    document.head.append(script);
}""",
)

private fun say(module: JsAny, message: Int8Array): Unit = js("module(message)")

internal actual fun preferencesPlace(preferences: Preferences): String = preferences.prefix

private val ANSWERS_WITHIN = 60.seconds
