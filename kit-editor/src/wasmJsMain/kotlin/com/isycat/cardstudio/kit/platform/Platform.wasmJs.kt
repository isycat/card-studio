@file:OptIn(ExperimentalWasmJsInterop::class)
@file:Suppress("UnusedParameter") // The js() helpers' parameters are read by their JavaScript.

package com.isycat.cardstudio.kit.platform

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.await
import org.khronos.webgl.Int8Array
import org.khronos.webgl.toByteArray
import kotlin.js.Promise

actual val ioDispatcher: CoroutineDispatcher get() = Dispatchers.Default

/**
 * A site that doesn't share its pictures with other sites, as most don't, is asked through the web app's own proxy, where
 * the page names one. An answer the page could read, even a refusal, stands.
 */
actual suspend fun fetchBytes(url: String): ByteArray = fetched(url).await<Int8Array>().toByteArray()

private fun fetched(url: String): Promise<Int8Array> = js(
    """(async () => {
        const bytes = async (answer, why) => {
            if (!answer.ok) throw new Error(await why(answer));
            return new Int8Array(await answer.arrayBuffer());
        };
        const proxy = document.querySelector('meta[name="cardstudio-image-proxy"]')?.content;
        let direct;
        try {
            direct = await fetch(url);
        } catch (e) {
            if (!proxy || !/^https?:/i.test(url)) throw e;
            const through = await fetch(proxy + (proxy.includes('?') ? '&' : '?') + 'u=' + encodeURIComponent(url));
            return bytes(through, async (r) => (await r.text()).trim() || ('The picture proxy answered ' + r.status));
        }
        return bytes(direct, async (r) => 'The web address answered ' + r.status);
    })()""",
)
