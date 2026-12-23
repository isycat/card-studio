@file:OptIn(ExperimentalWasmJsInterop::class)
@file:Suppress("UnusedParameter") // The JavaScript reads them.

package com.isycat.cardstudio.kit.platform

import com.isycat.cardstudio.kit.io.Basics
import com.isycat.cardstudio.kit.io.BundledFiles
import com.isycat.cardstudio.kit.io.Tar
import com.isycat.cardstudio.kit.pictures.PictureFile
import com.isycat.cardstudio.kit.pictures.betweenPieces
import com.isycat.cardstudio.kit.pictures.onDecoding
import com.isycat.compose.web.bytesOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.await
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.khronos.webgl.Int8Array
import kotlin.js.Promise

/**
 * The web app's site, as the generators read it: the files they carry, under `res/` as its `res/index.txt` lists them,
 * and the asset packs, each file kept once and found by its pack's manifest under `m/` ([PackManifest]). The packs may
 * be kept elsewhere, as the hosted site keeps them in a storage bucket: the page names where in its `cardstudio-packs`
 * meta tag; else they're the site's own `assets/`.
 */
object SiteFiles {
    private const val RESOURCES = "res/"
    private const val PACKS = "assets/"
    private const val PIECE = 512 * 1024
    private val loaded = mutableSetOf<String>()

    init {
        onDecoding = { began -> if (began) PageWork.begin() else PageWork.end() }
        betweenPieces = ::pause
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Each pack's manifest, fetched once however many of its files are asked for at once.
    private val manifests = mutableMapOf<String, Deferred<PackManifest?>>()

    /** Where the packs are: the page's `cardstudio-packs` meta tag, or the site's own `assets/`. */
    private val packs: String by lazy { packsMeta()?.takeIf { it.isNotBlank() }?.let { if (it.endsWith('/')) it else "$it/" } ?: PACKS }

    /**
     * What the site has at [path] (`res/…`, or `assets/<pack>/<path in the pack>`), or null when it has nothing there
     * (it answers 404, or the pack's manifest has no such file). Fails when it can't be asked or answers otherwise, as
     * while its server restarts: worth trying again.
     */
    suspend fun file(path: String): ByteArray? = addressOf(path)?.let { fetched(it) }

    // Where the site has [path]; null when it's in a pack that has no such file.
    private suspend fun addressOf(path: String): String? {
        if (!path.startsWith(PACKS)) return path
        val inPack = path.removePrefix(PACKS)
        val file = manifest(inPack.substringBefore('/'))?.fileFor(inPack.substringAfter('/')) ?: return null
        return packs + file
    }

    private suspend fun fetched(url: String): ByteArray? = fetchOrNull(url).await<JsAny?>()?.let(::bytesOf)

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

    /** What the site has at [path], or null when it has nothing there, tried until it answers ([Backoff]). */
    suspend fun fileWhenReachable(path: String): ByteArray? = Backoff.retried { file(path) }

    /** The picture file the site has at [path], as [fileWhenReachable] finds it. */
    suspend fun pictureWhenReachable(path: String): PictureFile? = PageWork.during {
        Backoff.retried {
            addressOf(path)?.let { fetchOrNull(it).await<JsAny?>() }?.let { PictureFile(it.unsafeCast<Int8Array>()) }
        }
    }

    /** Whether every file under [prefix] has been [load]ed. */
    fun has(prefix: String): Boolean = prefix in loaded

    /**
     * Fetches every file the site carries under [prefix] (`riftbound/`) into [BundledFiles]. It fails if the site can't
     * be reached for any of them, keeping the ones it fetched, so trying again fetches only the rest. One the site turns
     * out not to have is left out, and said so in the browser's console. The plugin's basics ([Basics]) are fetched too.
     */
    suspend fun load(prefix: String) {
        if (prefix in loaded) return
        val index = file("${RESOURCES}index.txt") ?: error("The site has no list of its files")
        val paths = index.decodeToString().lines().map { it.trim() }.filter { it.startsWith(prefix) }
        coroutineScope {
            paths.filterNot(BundledFiles::has).map { path ->
                async { file("$RESOURCES$path")?.let { BundledFiles.keep(path, it) } ?: println("The site has no $RESOURCES$path") }
            }.awaitAll()
        }
        loadBasics(prefix)
        loaded += prefix
    }

    // The plugin's basics bundle, from where the packs are. Its address names its content, so the browser caches it for good.
    private suspend fun loadBasics(prefix: String) {
        val basics = BundledFiles.read(Basics.pinPath(prefix))?.decodeToString()?.let(Basics::parse) ?: return
        val bundle = fetchOrNull(packs + basics.path).await<JsAny?>() ?: error("The site doesn't have the card designs")
        var sincePause = 0
        Tar.files(inPieces(gunzipped(bundle).await())).forEach { (path, bytes) ->
            BundledFiles.keep(path, bytes)
            sincePause += bytes.size
            if (sincePause >= PIECE) {
                sincePause = 0
                pause()
            }
        }
    }

    // [array]'s bytes, copied a piece at a time: a whole bundle at once would hold up the page.
    private suspend fun inPieces(array: JsAny): ByteArray {
        val bytes = ByteArray(sizeOf(array))
        for (from in bytes.indices step PIECE) {
            bytesOf(part(array, from, minOf(from + PIECE, bytes.size))).copyInto(bytes, from)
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
