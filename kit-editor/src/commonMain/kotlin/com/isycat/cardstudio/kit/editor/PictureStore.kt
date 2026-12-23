package com.isycat.cardstudio.kit.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.cardstudio.kit.io.isFile
import com.isycat.cardstudio.kit.io.parentFile
import com.isycat.cardstudio.kit.io.readBytes
import com.isycat.cardstudio.kit.pictures.PictureCache
import com.isycat.cardstudio.kit.pictures.PictureSources
import com.isycat.cardstudio.kit.pictures.decodePicture
import com.isycat.cardstudio.kit.pictures.rasterOf
import com.isycat.cardstudio.kit.platform.ConcurrentMap
import com.isycat.cardstudio.kit.platform.concurrentSet
import com.isycat.cardstudio.kit.platform.fetchBytes
import com.isycat.cardstudio.kit.platform.getOrPut
import com.isycat.cardstudio.kit.platform.ioDispatcher
import com.isycat.cardstudio.kit.platform.keepPictures
import com.isycat.cardstudio.kit.platform.set
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.io.encoding.Base64
import org.jetbrains.skia.Image as SkiaImage

/**
 * Every picture a card of type [C] draws, by the sources the card names them with ([PictureSources]): files (relative to
 * [cardDir] when not whole), web addresses, and pictures that so far only exist in memory (pasted, or carried in by an
 * imported card) until the card is saved. A game says where its other pictures come from ([stored]: its design's own,
 * say) and which pictures a card names ([sources], [rename]).
 *
 * [picture] answers at once with what it has. A web address it hasn't got yet is fetched in the background and answers
 * null until then; [version] goes up when it arrives, so whoever built the card without it builds it again. It's safe
 * to ask from the scene thread while the UI changes it. A [userAgent] is sent with each fetch, for sites that ask
 * every client to say who it is.
 */
@Suppress("TooManyFunctions") // One holder for the card's pictures, asked by both the renderer and the editor.
abstract class PictureStore<C>(
    val paths: PictureSources,
    private val userAgent: String? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher),
) {
    /** The folder relative sources are read from: the open card's. */
    @Volatile
    var cardDir: LocalFile? = null

    /** Goes up whenever a picture arrives or is forgotten, so cards drawn before it are drawn again. */
    var version by mutableIntStateOf(0)
        private set

    /**
     * Told when a picture from the web can't be used: it couldn't be fetched, or what came isn't a picture. The editor
     * says so ([CardActions]).
     */
    var onWebPictureFailed: (source: String, problem: String) -> Unit = { _, _ -> }

    private val pending = ConcurrentMap<String, ByteArray>()

    // What was fetched, as it came, so a picture let go from [pixels] is decoded again rather than fetched again.
    private val downloaded = ConcurrentMap<String, Fetched>()
    private val fetching: MutableSet<String> = concurrentSet()

    // The pictures in memory and fetched, decoded into their pixels once ([rasterOf]), so drawing them decodes nothing.
    private val pixels = PictureCache()

    /** What a fetch brought, or null [bytes] when it failed or isn't a picture, kept either way so it's tried once. */
    private class Fetched(val bytes: ByteArray?)

    /** Every picture [card] names. */
    abstract fun sources(card: C): List<String>

    /** [card] with every source in [renames] replaced. */
    abstract fun rename(card: C, renames: Map<String, String>): C

    /** [card] without the pictures whose sources are in [sources]. */
    abstract fun without(card: C, sources: Set<String>): C

    /**
     * Whether [source] can be named in a card link ([CardLinks]): a picture on the web, which anyone opening it can
     * fetch, or one the game names. A file, or a picture only in memory or in the card, is the user's own, and too big
     * for a link.
     */
    open fun linkable(source: String): Boolean =
        paths.isWeb(source) || !(isPending(source) || paths.isEmbedded(source) || paths.isFile(source))

    /** A picture that's neither only in memory nor on the web ([isWeb]): a file, or one of the game's own. */
    protected abstract fun stored(src: String): SkiaImage?

    /** Forgets what [stored] read for [source], so it's read again. */
    protected abstract fun forgetStored(source: String)

    /** Whether [src] is fetched from the web. */
    protected open fun isWeb(src: String): Boolean = paths.isWeb(src)

    fun picture(src: String): SkiaImage? {
        val bytes = pending[src]
        return when {
            bytes != null -> pixels.getOrPut(src) { rasterOf(bytes) }
            paths.isEmbedded(src) -> pixels.getOrPut(src) { embedded(src)?.let(::rasterOf) }
            isWeb(src) -> fetched(src, web = true) { fetchBytes(src, userAgent) }
            else -> stored(src)
        }
    }

    /**
     * The picture kept under [key]: what [cached] has at once, or else, once [load] has fetched it in the background
     * (tried once), what it fetched. Null until then.
     */
    protected fun fetched(
        key: String,
        cached: () -> ByteArray? = { null },
        web: Boolean = false,
        load: suspend () -> ByteArray,
    ): SkiaImage? {
        pixels[key]?.let { return it.image }
        // Fetched before (or cached by the game) but let go from the pixels: decoded again, not fetched again.
        val had = downloaded[key] ?: cached()?.let { Fetched(it).also { fetched -> downloaded[key] = fetched } }
        if (had != null) return pixels.put(key, had.bytes?.let(::rasterOf))
        if (fetching.add(key)) {
            scope.launch {
                val loaded = runCatching { load() }
                // Decoded away from the UI thread where the platform can (the browser's worker).
                val image = loaded.getOrNull()?.let { bytes -> suspendCoroutine { done -> decodePicture(bytes) { done.resume(it) } } }
                downloaded[key] = Fetched(loaded.getOrNull()?.takeIf { image != null })
                pixels.put(key, image)
                fetching.remove(key)
                withContext(Dispatchers.Main) {
                    changed()
                    if (web && image == null) onWebPictureFailed(key, loaded.exceptionOrNull()?.message ?: "It isn't a picture")
                }
            }
        }
        return null
    }

    /** Pictures that came with an imported card, by the names its sources use. */
    fun adopt(images: Map<String, ByteArray>) {
        images.forEach { (name, bytes) ->
            pending[name] = bytes
            pixels.remove(name)
        }
        changed()
    }

    /**
     * Keeps [bytes] (a pasted picture, or a file picked in the browser) under a name no other picture has, nor any source
     * in [taken] (the open card's), and returns that name as its source: a picture picked in place of a missing
     * `art.png` that's also called art.png is a new source, so the card it's on changes and is drawn again.
     */
    fun addPending(suggested: String, bytes: ByteArray, taken: Collection<String> = emptySet()): String {
        val stem = suggested.substringBeforeLast('.').ifBlank { "art" }
        val ext = suggested.substringAfterLast('.', "png")
        val name =
            generateSequence(1) { it + 1 }.map { if (it == 1) "$stem.$ext" else "$stem-$it.$ext" }
                .first { !pending.containsKey(it) && it !in taken }
        pending[name] = bytes
        return name
    }

    fun isPending(source: String): Boolean = pending.containsKey(source)

    /** The file [source] is read from, if it's a file. */
    fun fileOf(source: String): LocalFile? = if (pending.containsKey(source)) null else paths.fileFor(source, cardDir)

    /** Whether [source] can be read again from where it came from: not a picture only in memory. */
    open fun canReload(source: String): Boolean = !pending.containsKey(source)

    /** Reads [source] again from where it came from, as after it was changed elsewhere. */
    fun reload(source: String) {
        forget(source)
        changed()
    }

    /** Reads every picture [card] names again from where it came from. */
    fun reloadAll(card: C) {
        sources(card).filter(::canReload).forEach(::forget)
        changed()
    }

    private fun forget(source: String) {
        downloaded.remove(source)
        pixels.remove(source)
        forgetStored(source)
    }

    /**
     * Writes the in-memory pictures [card] uses into `<card name>-art` beside [cardFile] and returns the card with its
     * sources pointing at them by their whole paths. A picture that's already a file is left where it is.
     */
    fun writePending(card: C, cardFile: LocalFile): C {
        val used = sources(card).filter { pending.containsKey(it) }.distinct()
        if (used.isEmpty()) return card
        val renames = keepPictures(cardFile, used.associateWith { checkNotNull(pending[it]) }, paths::pathFor)
        cardDir = cardFile.parentFile
        return rename(card, renames)
    }

    /**
     * [card] with every picture it has in memory or in a file kept in the card itself, as a data URL, so it opens on any
     * computer and in the browser. Pictures on the web, and the game's own, stay as they are.
     */
    fun withPicturesInside(card: C): C {
        val renames = sources(card).distinct().mapNotNull { source ->
            val bytes = pending[source] ?: fileOf(source)?.takeIf { it.isFile }?.let { runCatching { it.readBytes() }.getOrNull() }
            bytes?.let { source to dataUrl(source, it) }
        }.toMap()
        return if (renames.isEmpty()) card else rename(card, renames)
    }

    private fun dataUrl(source: String, bytes: ByteArray): String {
        val type = when (source.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg" -> "jpeg"
            "webp" -> "webp"
            "gif" -> "gif"
            "bmp" -> "bmp"
            "svg" -> "svg+xml"
            else -> "png"
        }
        return "data:image/$type;base64,${Base64.encode(bytes)}"
    }

    /** Draws the card again, as after the game's own pictures changed. */
    protected fun changed() {
        version++
    }

    /** The picture a data URL ([PictureSources.isEmbedded]) carries, or null when it isn't one that can be read. */
    private fun embedded(src: String): ByteArray? =
        src.substringAfter(";base64,", "").takeIf { it.isNotEmpty() }?.let { runCatching { Base64.decode(it) }.getOrNull() }
}
