package com.isycat.cardstudio.kit.pictures

import com.isycat.cardstudio.kit.platform.locked
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image

/**
 * [bytes] (a PNG, a JPEG, any picture Skia reads) decoded into its pixels, once: an image of them, which Skia draws
 * without decoding anything. An image made straight from the bytes is decoded lazily, and again on a later draw whenever
 * Skia's own cache has let its pixels go, which on a large picture costs a repaint 100 ms or more. Null when the bytes
 * aren't a picture. The encoded image and the bitmap made on the way are closed at once: their native memory is otherwise
 * freed only when the garbage collector next runs, and on a large picture that is tens of megabytes each.
 */
fun rasterOf(bytes: ByteArray): Image? = runCatching {
    // Skia's managed types are not AutoCloseable on wasmJs, so `use` is not available in common code.
    val encoded = Image.makeFromEncoded(bytes)
    try {
        val pixels = Bitmap.makeFromImage(encoded)
        try {
            pixels.setImmutable()
            Image.makeFromBitmap(pixels)
        } finally {
            pixels.close()
        }
    } finally {
        encoded.close()
    }
}.getOrNull()

/**
 * The pictures used last, by key, up to [limit] bytes of their pixels (four a pixel): reading one makes it the newest,
 * and the oldest are let go while there are more, though the newest is always kept. A picture that isn't there is kept
 * as null, so it isn't looked for again. Meant for decoded pictures ([rasterOf]), which hold all their pixels. Safe to
 * use from several threads at once.
 */
class PictureCache(private val limit: Long = DEFAULT_LIMIT) {
    /** A picture kept, or null for one that couldn't be read, and the [bytes] of its pixels. */
    class Entry(val image: Image?, val bytes: Long)

    // Oldest first: each one read is taken out and put back at the end.
    private val entries = LinkedHashMap<String, Entry>()

    /** How many bytes of pixels the pictures kept hold. */
    var bytes = 0L
        private set

    operator fun get(key: String): Entry? = locked(this) { entries.remove(key)?.also { entries[key] = it } }

    /** [image] kept under [key], as the newest. */
    fun put(key: String, image: Image?): Image? = locked(this) {
        entries.remove(key)?.let { if (it.image !== image) dropped(it) else bytes -= it.bytes }
        val entry = Entry(image, image?.let { it.width.toLong() * it.height * BYTES_PER_PIXEL } ?: 0L)
        entries[key] = entry
        bytes += entry.bytes
        while (bytes > limit && entries.size > 1) {
            val oldest = entries.keys.first()
            entries.remove(oldest)?.let(::dropped)
        }
        image
    }

    /** What's under [key], or else what [make] makes, kept. */
    inline fun getOrPut(key: String, make: () -> Image?): Image? {
        val kept = get(key)
        return if (kept != null) kept.image else put(key, make())
    }

    fun remove(key: String) {
        locked(this) { entries.remove(key)?.let(::dropped) }
    }

    private fun dropped(entry: Entry) {
        bytes -= entry.bytes
        entry.image?.let(ReducedPictures::forget)
    }

    fun clear() {
        locked(this) {
            entries.values.forEach { entry -> entry.image?.let(ReducedPictures::forget) }
            entries.clear()
            bytes = 0L
        }
    }

    companion object {
        /** How many bytes of pixels a cache keeps by default: about five full-size frames' layers at four times the size. */
        const val DEFAULT_LIMIT = 768L * 1024 * 1024

        private const val BYTES_PER_PIXEL = 4
    }
}
