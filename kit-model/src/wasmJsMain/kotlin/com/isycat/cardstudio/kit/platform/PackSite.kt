@file:OptIn(ExperimentalWasmJsInterop::class)
@file:Suppress("UnusedParameter") // The JavaScript reads them.

package com.isycat.cardstudio.kit.platform

import com.isycat.cardstudio.kit.io.Basics
import com.isycat.cardstudio.kit.io.Tar
import com.isycat.cardstudio.kit.pictures.PictureFile
import com.isycat.cardstudio.kit.pictures.betweenPieces
import com.isycat.cardstudio.kit.pictures.bytesOf
import com.isycat.cardstudio.kit.pictures.onDecoding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.await
import org.khronos.webgl.Int8Array
import kotlin.js.Promise

/**
 * Where the browser gets the card designs' files from: the asset packs, each file kept once and found by its pack's
 * manifest under `m/` ([PackManifest]), and the plugins' bundles ([Basics]). The page names the address in its
 * `cardstudio-packs` meta tag, as a hosted page does whose packs are in a storage bucket; else it's the site's own `assets/`.
 */
object PackSite {
    private const val PACKS = "assets/"
    private const val PIECE = 512 * 1024

    init {
        onDecoding = { began -> if (began) PageWork.begin() else PageWork.end() }
        betweenPieces = ::pause
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Each pack's manifest, fetched once however many of its files are asked for at once.
    private val manifests = mutableMapOf<String, Deferred<PackManifest?>>()

    /** Where the packs are: the page's `cardstudio-packs` meta tag, or the site's own `assets/`. */
    private val packs: String by lazy { packsMeta()?.takeIf { it.isNotBlank() }?.let { if (it.endsWith('/')) it else "$it/" } ?: PACKS }

    // Where the file at [path] in [pack] is; null when the pack has no such file.
    private suspend fun addressOf(pack: String, path: String): String? = manifest(pack)?.fileFor(path)?.let { packs + it }

    private suspend fun fetched(url: String): ByteArray? = fetchOrNull(url).await<JsAny?>()?.let { bytesOf(it.unsafeCast<Int8Array>()) }

    // The pack's manifest; null when the site has none. One that couldn't be fetched is asked for again next time.
    private suspend fun manifest(pack: String): PackManifest? {
        val fetching = manifests.getOrPut(pack) {
            scope.async {
                val text = fetched("${packs}m/$pack.tsv")?.decodeToString()
                pause()
                text?.let { PackManifest.parse(it) { pause() } }
            }
        }
        return runCatching { fetching.await() }.getOrElse { problem ->
            manifests.remove(pack)
            throw problem
        }
    }

    /**
     * The picture file at [path] in the asset pack called [pack], tried until the site answers ([Backoff]); null when the
     * pack has no such file.
     */
    suspend fun picture(pack: String, path: String): PictureFile? = PageWork.during {
        Backoff.retried {
            addressOf(pack, path)?.let { fetchOrNull(it).await<JsAny?>() }?.let { PictureFile(it.unsafeCast<Int8Array>()) }
        }
    }

    /** The files of the bundle [basics], by path. Its address names its content, so the browser caches it for good. */
    suspend fun bundle(basics: Basics): Map<String, ByteArray> = PageWork.during {
        val bundle = fetchOrNull(packs + basics.path).await<JsAny?>() ?: error("The site doesn't have the card designs")
        val files = HashMap<String, ByteArray>()
        var sincePause = 0
        Tar.files(inPieces(gunzipped(bundle).await())).forEach { (path, bytes) ->
            files[path] = bytes
            sincePause += bytes.size
            if (sincePause >= PIECE) {
                sincePause = 0
                pause()
            }
        }
        files
    }

    // [array]'s bytes, copied a piece at a time: a whole bundle at once would hold up the page.
    private suspend fun inPieces(array: JsAny): ByteArray {
        val bytes = ByteArray(sizeOf(array))
        for (from in bytes.indices step PIECE) {
            bytesOf(part(array, from, minOf(from + PIECE, bytes.size)).unsafeCast<Int8Array>()).copyInto(bytes, from)
            pause()
        }
        return bytes
    }
}

private fun packsMeta(): String? = js("document.querySelector('meta[name=\"cardstudio-packs\"]')?.content ?? null")

private fun sizeOf(array: JsAny): Int = js("array.length")

private fun part(array: JsAny, from: Int, to: Int): JsAny = js("array.subarray(from, to)")

private fun gunzipped(bytes: JsAny): Promise<JsAny> = js(
    """new Response(new Blob([bytes]).stream().pipeThrough(new DecompressionStream('gzip'))).arrayBuffer().then((b) => new Int8Array(b))""",
)

// Each part of the path is sent as itself: a name with + or # in it (MTG's +1.svg) is that name. An address on another
// site (the packs' bucket) keeps its own beginning.
private fun fetchOrNull(url: String): Promise<JsAny?> = js(
    """fetch((() => {
        const at = url.indexOf('://') < 0 ? 0 : url.indexOf('/', url.indexOf('://') + 3) + 1;
        return url.slice(0, at) + url.slice(at).split('/').map(encodeURIComponent).join('/');
    })()).then((r) => {
        if (r.status === 404) return null;
        if (!r.ok) throw new Error('The site answered ' + r.status);
        return r.arrayBuffer().then((b) => new Int8Array(b));
    })""",
)
