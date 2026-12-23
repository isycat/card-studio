package com.isycat.cardstudio.kit.platform

import androidx.compose.ui.input.pointer.PointerIcon
import com.isycat.compose.web.BrowserHttp
import com.isycat.compose.web.bytesOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.await
import kotlin.js.Promise
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

actual val ioDispatcher: CoroutineDispatcher get() = Dispatchers.Default

actual fun currentTimeMillis(): Long = dateNow().toLong()

@OptIn(ExperimentalWasmJsInterop::class)
private fun dateNow(): Double = js("Date.now()")

// The browser sends its own User-Agent; a page can't change it.
actual suspend fun fetchBytes(url: String, userAgent: String?): ByteArray {
    val direct = runCatching { BrowserHttp.get(url) }
    // An answer the page could read, even a refusal, stands. One it wasn't let read is a site that doesn't share its
    // pictures with other sites, as most don't: the web app's own proxy, where the page names one, fetches it instead.
    val unread = direct.exceptionOrNull()?.message?.startsWith("The web address answered") == false
    val proxy = imageProxy()?.takeIf { url.startsWith("http://") || url.startsWith("https://") }
    if (!unread || proxy == null) return direct.getOrThrow()
    return bytesOf(proxied(proxy, url).await<JsAny?>())
}

@OptIn(ExperimentalWasmJsInterop::class)
private fun imageProxy(): String? = js("document.querySelector('meta[name=\"cardstudio-image-proxy\"]')?.content || null")

// The proxy says why it couldn't fetch a picture in its answer's text.
@OptIn(ExperimentalWasmJsInterop::class)
@Suppress("UnusedParameter") // The JavaScript reads them.
private fun proxied(proxy: String, url: String): Promise<JsAny?> = js(
    """fetch(proxy + (proxy.includes('?') ? '&' : '?') + 'u=' + encodeURIComponent(url)).then(async (r) => {
        if (!r.ok) throw new Error((await r.text()).trim() || ('The picture proxy answered ' + r.status));
        return new Int8Array(await r.arrayBuffer());
    })""",
)

actual fun plainNumber(value: Double, decimals: Int): String {
    val scale = 10.0.pow(decimals)
    val scaled = (abs(value) * scale).roundToLong()
    val sign = if (value < 0 && scaled != 0L) "-" else ""
    val whole = scaled / scale.toLong()
    val fraction = (scaled % scale.toLong()).toString().padStart(decimals, '0').trimEnd('0')
    return sign + whole + if (fraction.isEmpty()) "" else ".$fraction"
}

actual val MovePointer: PointerIcon get() = PointerIcon.Hand
