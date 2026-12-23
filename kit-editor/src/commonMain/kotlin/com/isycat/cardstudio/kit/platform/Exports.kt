package com.isycat.cardstudio.kit.platform

import com.isycat.cardstudio.kit.io.LocalFile
import kotlinx.coroutines.CoroutineDispatcher

/**
 * A thread of its own called [name], for work that mustn't run on two threads at once (laying out and drawing cards).
 * The browser has one thread, so there it's that one.
 */
expect fun singleThread(name: String): CoroutineDispatcher

/** One layer of a layered file: [width] x [height] pixels of straight RGBA, rows top to bottom, at [left], [top]. */
class LayeredPart(val name: String, val width: Int, val height: Int, val rgba: ByteArray, val left: Int, val top: Int)

/**
 * Writes [parts] (bottom first) on a [width] x [height] canvas to [file], as a layered file of the kind its name says: a
 * Photoshop (.psd) or Affinity Photo (.afphoto) document. Slow for a full-size card; call it off the UI thread.
 */
expect suspend fun writeLayered(file: LocalFile, width: Int, height: Int, parts: List<LayeredPart>)

/**
 * Opens an exported [file] with the app the system opens its kind with, or shows it in its folder where there's none.
 * In the browser, where an export is a download the browser shows, it does nothing.
 */
expect fun openExported(file: LocalFile): Result<Unit>
