@file:OptIn(ExperimentalWasmJsInterop::class, ExperimentalSkikoApi::class)
@file:Suppress("UnusedParameter") // The JavaScript reads them.

package com.isycat.cardstudio.kit.pictures

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Pixmap
import org.jetbrains.skia.webext.installPixelsFromArrayBuffer
import org.jetbrains.skiko.ExperimentalSkikoApi
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.io.encoding.Base64

/** Told true as the worker thread is given a picture to decode, and false once it's done. */
var onDecoding: (began: Boolean) -> Unit = {}

/** Run between the pieces a large picture's pixels are copied in, for the page to pause there. */
var betweenPieces: suspend () -> Unit = {}

actual fun decodePicture(file: PictureFile, stored: Boolean, done: (Image?) -> Unit) {
    // The format is told from the file's first chunks. Where they run past HEAD, as a long comment might, Skia decodes it.
    val format = LosslessFormat.of(file.start(HEAD))
    if (format == null) {
        done(skiaDecoded(file, stored))
        return
    }
    onDecoding(true)
    WorkerDecoder.decode(file, format, stored) { image ->
        onDecoding(false)
        done(image)
    }
}

actual suspend fun pictureOf(info: ImageInfo, pixels: ByteArray): Image {
    val whole = Int8Array(pixels.size)
    for (from in pixels.indices step PIECE_BYTES) {
        if (from > 0) betweenPieces()
        whole.set(jsBytesOf(pixels, from, minOf(PIECE_BYTES, pixels.size - from)), from)
    }
    if (pixels.size > PIECE_BYTES) betweenPieces()
    return pictureOf(info, listOf(whole.buffer))
}

// How many of Kotlin's bytes are copied into JavaScript at once: each is a step of a loop.
private const val PIECE_BYTES = 1_000_000

// The rows of a picture [width] across that are copied at once.
private fun rowsAPiece(width: Int): Int = maxOf(1, PIECE_PIXELS / width)

// [pieces] are the picture's rows, [rowsAPiece] at a time.
private suspend fun pictureOf(info: ImageInfo, pieces: List<ArrayBuffer>): Image {
    if (pieces.size == 1) return pieceOf(info, pieces[0])
    // Not a Bitmap's memory: that's filled with zeros first, all at once.
    val whole = Data.makeUninitialized(info.computeMinByteSize())
    val target = Pixmap.make(info, whole, info.minRowBytes)
    try {
        val rows = rowsAPiece(info.width)
        pieces.forEachIndexed { i, buffer ->
            betweenPieces()
            val top = i * rows
            val piece = pieceOf(info.withWidthHeight(info.width, minOf(rows, info.height - top)), buffer)
            try {
                check(piece.readPixels(target, 0, -top, false)) { "Skia took no pixels" }
            } finally {
                piece.close()
            }
        }
        betweenPieces()
        return Image.makeRaster(info, whole, info.minRowBytes)
    } finally {
        target.close()
        whole.close()
    }
}

// [pixels] as a picture, copied in one block.
private suspend fun pieceOf(info: ImageInfo, pixels: ArrayBuffer): Image {
    val bitmap = Bitmap()
    try {
        check(bitmap.installPixelsFromArrayBuffer(info, pixels, info.minRowBytes)) { "Skia took no pixels" }
        bitmap.setImmutable()
        return Image.makeFromBitmap(bitmap)
    } finally {
        bitmap.close()
    }
}

// How many pixels go from JavaScript into Skia at once: 6 MB, which go in one block.
private const val PIECE_PIXELS = 750_000

// How much of a file is looked at to tell its format.
private const val HEAD = 4096

private fun skiaDecoded(file: PictureFile, stored: Boolean): Image? = if (stored) storedPixelsOf(file.bytes) else rasterOf(file.bytes)

/** What the worker answers for a picture: its size and pixels, its reduced copies, or the problem. */
private typealias WorkerAnswer =
    (width: Int, height: Int, pixels: JsAny?, reduced: JsArray<ArrayBuffer>?, problem: String?) -> Unit

/**
 * Decodes pictures on a worker thread with the browser's own decoder, reading the pixels back through WebGL so nothing
 * premultiplies or colour-manages them on the way, and premultiplying them the way Skia's decoder for the format does.
 * The pixels go into Skia in one copy.
 *
 * Before the first picture it decodes two reference pictures, a PNG and a lossless WebP holding every pairing of
 * colour and alpha, both ways, and uses the worker only if every pixel matches Skia's. Until that's known, pictures
 * wait; where it fails (a browser without WebGL in workers, or a decoder that differs), Skia decodes everything.
 */
private object WorkerDecoder {
    private enum class State { UNKNOWN, CHECKING, WORKER, SKIA }

    private class Request(val file: PictureFile, val format: LosslessFormat, val stored: Boolean, val done: (Image?) -> Unit)

    private var state = State.UNKNOWN
    private val waiting = ArrayList<Request>()
    private var worker: JsAny? = null
    private var nextId = 0
    private val answers = HashMap<Int, WorkerAnswer>()

    fun decode(file: PictureFile, format: LosslessFormat, stored: Boolean, done: (Image?) -> Unit) {
        when (state) {
            State.WORKER -> viaWorker(file, format, stored, done = done)
            State.SKIA -> done(skiaDecoded(file, stored))
            State.CHECKING -> waiting += Request(file, format, stored, done)
            State.UNKNOWN -> {
                waiting += Request(file, format, stored, done)
                check()
            }
        }
    }

    private fun settle(next: State, why: String) {
        state = next
        val where = if (next == State.WORKER) "on a worker thread" else "by Skia on the UI thread"
        println("cardSTUDIO pictures: decoded $where ($why)")
        val queued = waiting.toList()
        waiting.clear()
        // Each in a task of its own: the browser copies a file to hand it to the worker.
        queued.forEach { Arrivals.next { decode(it.file, it.format, it.stored, it.done) } }
    }

    private fun check() {
        state = State.CHECKING
        worker = runCatching { startWorker(WORKER_SCRIPT) }.getOrNull()
        if (worker == null) return settle(State.SKIA, "no worker")
        val cases = listOf(REFERENCE_PNG to LosslessFormat.PNG, REFERENCE_WEBP to LosslessFormat.WEBP).flatMap { (encoded, format) ->
            val file = PictureFile(Base64.decode(encoded))
            listOf(false, true).map { stored -> Triple(file, format, stored) }
        }
        var left = cases.size
        var problem: String? = null
        cases.forEach { (file, format, stored) ->
            viaWorker(file, format, stored, false) { image ->
                val expected = skiaDecoded(file, stored)
                val matches = image != null && expected != null && pixelsOf(image).contentEquals(pixelsOf(expected))
                if (!matches && problem == null) {
                    problem = "${format.name.lowercase()}${if (stored) " as stored" else ""} differs from Skia's"
                }
                image?.close()
                expected?.close()
                if (--left == 0) problem?.let { settle(State.SKIA, it) } ?: settle(State.WORKER, "matches Skia's pixels")
            }
        }
    }

    private fun viaWorker(file: PictureFile, format: LosslessFormat, stored: Boolean, fallBack: Boolean = true, done: (Image?) -> Unit) {
        val id = nextId++
        answers[id] = { width, height, pixels, reduced, problem ->
            if (pixels == null) {
                // The browser couldn't (a picture larger than WebGL takes): Skia can.
                if (fallBack) println("cardSTUDIO pictures: one decoded by Skia ($problem)")
                done(if (fallBack) skiaDecoded(file, stored) else null)
            } else if (fallBack) {
                Arrivals.next { installed(width, height, pixels.unsafeCast<ArrayBuffer>(), reduced, done) }
            } else {
                installed(width, height, pixels.unsafeCast<ArrayBuffer>(), null, done)
            }
        }
        val request = decodeRequest(id, file.js, format.type, if (stored) "" else format.premultiply)
        postDecode(worker!!, request) { answerId, width, height, pixels, reduced, problem ->
            answers.remove(answerId)?.invoke(width, height, pixels, reduced, problem)
        }
    }

    // The worker's premultiplied RGBA pixels as a Skia picture: one copy into Skia's memory, which the picture keeps.
    private fun installed(width: Int, height: Int, pixels: ArrayBuffer, reduced: JsArray<ArrayBuffer>?, done: (Image?) -> Unit) {
        suspend {
            val image = premultiplied(width, height, pixels)
            val copies = List(reduced?.length ?: 0) { i -> premultiplied(width shr (i + 1), height shr (i + 1), reduced!![i]!!) }
            ReducedPictures.keep(image, copies)
            image
        }.startCoroutine(Continuation(EmptyCoroutineContext) { done(it.getOrNull()) })
    }

    private suspend fun premultiplied(width: Int, height: Int, pixels: ArrayBuffer): Image =
        pictureOf(ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.PREMUL, ColorSpace.sRGB), piecesOf(pixels, width, height))

    // [pixels] as [pictureOf] takes them: each piece is copied out as it's asked for, not all of them at once.
    private fun piecesOf(pixels: ArrayBuffer, width: Int, height: Int): List<ArrayBuffer> {
        val row = width * BYTES_A_PIXEL
        val rows = rowsAPiece(width)
        return if (rows >= height) {
            listOf(pixels)
        } else {
            object : AbstractList<ArrayBuffer>() {
                override val size = (height + rows - 1) / rows

                override fun get(index: Int) = pixels.slice(index * rows * row, minOf(height, (index + 1) * rows) * row)
            }
        }
    }

    private const val BYTES_A_PIXEL = 4

    // [image]'s pixels as premultiplied RGBA, to compare.
    private fun pixelsOf(image: Image): ByteArray {
        val bitmap = Bitmap()
        try {
            bitmap.allocPixels(ImageInfo(image.width, image.height, ColorType.RGBA_8888, ColorAlphaType.PREMUL))
            image.readPixels(bitmap)
            return bitmap.readPixels() ?: ByteArray(0)
        } finally {
            bitmap.close()
        }
    }

    // A PNG and a lossless WebP, 256 × 256: red is x and alpha is y, so every pairing of the two is there, and green and
    // blue other values of x. Made with Pillow 13 (WebP with exact=True, so colour under no alpha is kept).
    private const val REFERENCE_PNG =
        "iVBORw0KGgoAAAANSUhEUgAAAQAAAAEACAYAAABccqhmAAADIElEQVR4nO3UAQkAMQDEsBs8zL/ivZAmUAs9e9t5V1Kwb9sZkGQA" +
            "EGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYA" +
            "EGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYA" +
            "EGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYA" +
            "EGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYA" +
            "EGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYA" +
            "EGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYA" +
            "EGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYA" +
            "EGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYA" +
            "EGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYA" +
            "EGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYAEGYA" +
            "EGYAEGYAEGYAEPYDmfMMBDcR4bsAAAAASUVORK5CYII="

    private const val REFERENCE_WEBP =
        "UklGRkQAAABXRUJQVlA4TDcAAAAv/8A/ELkKRPQ/dhEF73+ATNpm/k1Xws7M/xxMQNb0fuQ///nPf/7zn//85z//+c9//vOf/xoG" +
            "AA=="

    /**
     * The worker: decodes a picture with createImageBitmap, unpremultiplied and without colour conversion, reads its
     * pixels back with WebGL 2, premultiplies them as asked, and hands them back.
     */
    private const val WORKER_SCRIPT = """
const gl = new OffscreenCanvas(1, 1).getContext('webgl2', { premultipliedAlpha: false, antialias: false, depth: false, stencil: false });
const maxSize = gl ? gl.getParameter(gl.MAX_TEXTURE_SIZE) : 0;
function premultiply(p, how) {
  for (let i = 0; i < p.length; i += 4) {
    const a = p[i + 3];
    if (a === 255) continue;
    for (let c = i; c < i + 3; c++) p[c] = how === 'webp' ? (p[c] * a * 32897) >>> 23 : ((p[c] * a + 127) / 255) | 0;
  }
}
// The picture at half its size, each pixel the average of four, as a mipmap's next level.
function halved(p, width, height) {
  const w = width >> 1, h = height >> 1, row = width * 4, out = new Uint8Array(w * h * 4);
  for (let y = 0, o = 0; y < h; y++) {
    for (let i = y * 2 * row, end = i + w * 8; i < end; i += 8) {
      for (let c = i; c < i + 4; c++) out[o++] = (p[c] + p[c + 4] + p[c + row] + p[c + row + 4] + 2) >> 2;
    }
  }
  return out;
}
function reducedOf(pixels, width, height) {
  const reduced = [];
  for (let p = pixels, w = width, h = height; w * h > 1000000 && w % 2 === 0 && h % 2 === 0; w >>= 1, h >>= 1) {
    reduced.push((p = halved(p, w, h)).buffer);
  }
  return reduced;
}
onmessage = async (event) => {
  const { id, bytes, type, premultiplied } = event.data;
  try {
    if (!gl) throw new Error('no WebGL 2 in workers');
    const picture = await createImageBitmap(new Blob([bytes], { type }), { premultiplyAlpha: 'none', colorSpaceConversion: 'none' });
    const width = picture.width, height = picture.height;
    if (width > maxSize || height > maxSize) { picture.close(); throw new Error(width + ' x ' + height + ' is larger than WebGL takes'); }
    const texture = gl.createTexture();
    gl.bindTexture(gl.TEXTURE_2D, texture);
    gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
    gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false);
    gl.pixelStorei(gl.UNPACK_COLORSPACE_CONVERSION_WEBGL, gl.NONE);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, width, height, 0, gl.RGBA, gl.UNSIGNED_BYTE, picture);
    picture.close();
    const framebuffer = gl.createFramebuffer();
    gl.bindFramebuffer(gl.FRAMEBUFFER, framebuffer);
    gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, texture, 0);
    const pixels = new Uint8Array(width * height * 4);
    gl.pixelStorei(gl.PACK_ALIGNMENT, 1);
    gl.readPixels(0, 0, width, height, gl.RGBA, gl.UNSIGNED_BYTE, pixels);
    gl.bindFramebuffer(gl.FRAMEBUFFER, null);
    gl.deleteFramebuffer(framebuffer);
    gl.deleteTexture(texture);
    const error = gl.getError();
    if (error !== gl.NO_ERROR) throw new Error('WebGL error ' + error);
    if (premultiplied) premultiply(pixels, premultiplied);
    const reduced = reducedOf(pixels, width, height);
    postMessage({ id, width, height, pixels: pixels.buffer, reduced }, [pixels.buffer, ...reduced]);
  } catch (e) {
    postMessage({ id, problem: String(e && e.message || e) });
  }
};
"""
}

/**
 * Hands decoded pictures to the app one an animation frame. Each is uploaded to the GPU the first time it's drawn, which
 * for a frame layer at four times the size takes tens of milliseconds; pictures that finish decoding together would
 * otherwise all be uploaded in the same frame.
 */
private object Arrivals {
    private val queue = ArrayDeque<() -> Unit>()
    private var scheduled = false

    fun next(arrive: () -> Unit) {
        queue.addLast(arrive)
        schedule()
    }

    private fun schedule() {
        if (scheduled || queue.isEmpty()) return
        scheduled = true
        onNextFrame {
            scheduled = false
            queue.removeFirstOrNull()?.invoke()
            schedule()
        }
    }
}

// After the next frame is drawn, in a task of its own, so what a picture's arrival sets off isn't added to that frame's.
private fun onNextFrame(run: () -> Unit): Unit = js("{ requestAnimationFrame(() => setTimeout(run)); }")

private fun startWorker(script: String): JsAny = js("new Worker(URL.createObjectURL(new Blob([script], { type: 'text/javascript' })))")

// What the worker is asked to decode: [bytes] (a JS Int8Array) of the media [type], premultiplied as [premultiplied] says.
private fun decodeRequest(id: Int, bytes: JsAny, type: String, premultiplied: String): JsAny = js("({ id, bytes, type, premultiplied })")

// Sends [request] to [worker], and has its answer handed to [answered] (pixels null, and the problem, when it failed).
private fun postDecode(
    worker: JsAny,
    request: JsAny,
    answered: (id: Int, width: Int, height: Int, pixels: JsAny?, reduced: JsArray<ArrayBuffer>?, problem: String?) -> Unit,
): Unit = js(
    """{
        if (!worker.__answered) worker.onmessage = (e) => worker.__answered(e.data.id, e.data.width | 0, e.data.height | 0, e.data.pixels || null,
            e.data.reduced || null, e.data.problem || null);
        worker.__answered = answered;
        worker.postMessage(request);
    }""",
)
