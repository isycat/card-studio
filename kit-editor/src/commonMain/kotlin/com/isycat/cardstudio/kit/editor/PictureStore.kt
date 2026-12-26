package com.isycat.cardstudio.kit.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.isycat.cardstudio.kit.pictures.PictureCache
import com.isycat.cardstudio.kit.pictures.PictureSources
import com.isycat.cardstudio.kit.pictures.decodePicture
import com.isycat.cardstudio.kit.pictures.rasterOf
import com.isycat.cardstudio.kit.platform.ConcurrentMap
import com.isycat.cardstudio.kit.platform.concurrentSet
import com.isycat.cardstudio.kit.platform.fetchBytes
import com.isycat.cardstudio.kit.platform.filesStay
import com.isycat.cardstudio.kit.platform.ioDispatcher
import com.isycat.cardstudio.kit.platform.set
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import toolkit.files.FileKind
import toolkit.files.FilePath
import toolkit.files.FileStore
import kotlin.concurrent.Volatile
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.io.encoding.Base64
import org.jetbrains.skia.Image as SkiaImage

/**
 * Every picture a card of type [C] draws, by the sources the card names them with ([PictureSources]): files (relative to
 * [cardDir] when not whole), web addresses, and pictures that so far only exist in memory (pasted, or carried in by an
 * imported card) until the card is saved. Files are read from [files]. A game whose cards name pictures of its own
 * says where those come from ([own]), and every game which pictures a card names ([sources], [rename]).
 *
 * [picture] answers at once with what it has. A file or a web address it hasn't got yet is read in the background and
 * answers null until then; [version] goes up when it arrives, so whoever built the card without it builds it again
 * ([load] waits for them all). It's safe to ask from the scene thread while the UI changes it. What arrives is told of in
 * [scope]: the UI thread's, where an editor shows the card.
 */
@Suppress("TooManyFunctions") // One holder for the card's pictures, asked by both the renderer and the editor.
abstract class PictureStore<C>(
    val paths: PictureSources,
    private val files: FileStore,
    private val scope: CoroutineScope,
) {
    /** The folder relative sources are read from: the open card's. */
    @Volatile
    var cardDir: FilePath? = null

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
    private val jobs: MutableSet<Job> = concurrentSet()

    // The pictures in memory and fetched, decoded into their pixels once ([rasterOf]), so drawing them decodes nothing.
    private val pixels = PictureCache()

    /** What a fetch brought, or null [bytes] when it failed or isn't a picture, kept either way so it's tried once. */
    private class Fetched(val bytes: ByteArray?)

    /** Every picture [card] names. */
    abstract fun sources(card: C): List<String>

    /** [card] with every source in [renames] replaced. */
    abstract fun rename(card: C, renames: Map<String, String>): C

    /** A picture of the game's own, named its own way; null for one it doesn't know or hasn't yet ([fetched]). */
    protected open fun own(src: String): SkiaImage? = null

    /** Forgets what [own] read for [source], so it's read again. */
    protected open fun forgetOwn(source: String) = Unit

    /** [bytes], a picture file called [name], decoded into its pixels; null when it isn't one the game can draw. */
    protected open fun raster(name: String, bytes: ByteArray): SkiaImage? = rasterOf(bytes)

    /** Whether [src] is fetched from the web. */
    protected open fun isWeb(src: String): Boolean = paths.isWeb(src)

    fun picture(src: String): SkiaImage? {
        val bytes = pending[src]
        return when {
            bytes != null -> pixels.getOrPut(src) { raster(src, bytes) }
            paths.isEmbedded(src) -> pixels.getOrPut(src) { embedded(src)?.let { raster(src, it) } }
            isWeb(src) -> fetched(src, web = true) { fetchBytes(src) }
            paths.isFile(src) -> paths.fileFor(src, cardDir)?.let { file -> fetched(src, name = file.name) { files.read(file) } }
            else -> own(src)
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
        name: String = key,
        load: suspend () -> ByteArray,
    ): SkiaImage? {
        pixels[key]?.let { return it.image }
        // Read before (or cached by the game) but let go from the pixels: decoded again, not read again.
        val had = downloaded[key] ?: cached()?.let { Fetched(it).also { fetched -> downloaded[key] = fetched } }
        if (had != null) return pixels.put(key, had.bytes?.let { raster(name, it) })
        if (fetching.add(key)) {
            val job = scope.launch {
                val (loaded, image) = withContext(ioDispatcher) {
                    val loaded = runCatching { load() }
                    // Decoded away from the UI thread where the platform can (the browser's worker).
                    loaded to loaded.getOrNull()?.let { bytes ->
                        suspendCoroutine { done -> decodePicture(bytes) { done.resume(it) } } ?: raster(name, bytes)
                    }
                }
                downloaded[key] = Fetched(loaded.getOrNull()?.takeIf { image != null })
                pixels.put(key, image)
                fetching.remove(key)
                changed()
                if (web && image == null) onWebPictureFailed(key, loaded.exceptionOrNull()?.message ?: "It isn't a picture")
            }
            jobs.add(job)
            job.invokeOnCompletion { jobs.remove(job) }
        }
        return null
    }

    /** Reads every picture [card] names that isn't here yet, and returns once each is, or couldn't be read. */
    suspend fun load(card: C) = load(sources(card))

    /** Reads [sources], as [load] reads a card's. */
    suspend fun load(sources: List<String>) {
        withContext(ioDispatcher) { sources.forEach(::picture) }
        jobs.toList().joinAll()
    }

    /** The picture at [src], once it's read; null when it can't be. */
    suspend fun pictureOf(src: String): SkiaImage? {
        load(listOf(src))
        return picture(src)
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
    fun fileOf(source: String): FilePath? = if (pending.containsKey(source)) null else paths.fileFor(source, cardDir)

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
        forgetOwn(source)
    }

    /** The files [card] names that aren't there. */
    suspend fun missing(sources: List<String>): List<FilePath> =
        sources.distinct().mapNotNull(::fileOf).filter { files.kind(it) != FileKind.FILE }

    /**
     * Writes the in-memory pictures [card] uses into `<card name>-art` beside [cardFile], in [to], and returns the card
     * with its sources pointing at them by their whole paths. A picture that's already a file is left where it is. Where
     * files don't stay ([filesStay]), each is kept in the card itself.
     */
    suspend fun writePending(card: C, cardFile: FilePath, to: FileStore): C {
        if (!filesStay) return withPicturesInside(card)
        val folder = cardFile.sibling("${cardFile.nameWithoutExtension}-art")
        val renames = pendingOf(card).mapValues { (name, bytes) ->
            val file = folder.resolve(name)
            to.write(file, bytes)
            paths.pathFor(file)
        }
        return if (renames.isEmpty()) card else rename(card, renames)
    }

    /** [card] with every picture it has only in memory kept in the card itself, as a data URL. */
    fun withPendingInside(card: C): C {
        val renames = pendingOf(card).mapValues { (name, bytes) -> dataUrl(name, bytes) }
        return if (renames.isEmpty()) card else rename(card, renames)
    }

    private fun pendingOf(card: C): Map<String, ByteArray> = sources(card).distinct().mapNotNull { name -> pending[name]?.let { name to it } }.toMap()

    /**
     * [card] with every picture it has in memory or in a file kept in the card itself, as a data URL, so it opens on any
     * computer and in the browser. Pictures on the web, and the game's own, stay as they are.
     */
    suspend fun withPicturesInside(card: C): C {
        val renames = sources(card).distinct().mapNotNull { source ->
            val bytes = pending[source] ?: fileOf(source)?.let { runCatching { files.read(it) }.getOrNull() }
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
