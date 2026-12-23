package com.isycat.cardstudio.kit.platform

import androidx.compose.ui.input.pointer.PointerIcon
import kotlinx.coroutines.CoroutineDispatcher

/*
 * What the card editors do the platform's own way. On the desktop it's what they always did (java.io, AWT, the
 * native file dialogs); in the browser, the browser's file picker, downloads, fetch and storage.
 */

/** Where blocking work goes (reading files, fetching pictures): the desktop's IO threads, the browser's one thread. */
expect val ioDispatcher: CoroutineDispatcher

/** Milliseconds since 1970, as the system clock has it. */
expect fun currentTimeMillis(): Long

/** What [url] answers, or fails with why. [userAgent] is sent where the platform lets a client say who it is. */
expect suspend fun fetchBytes(url: String, userAgent: String? = null): ByteArray

/** [value] rounded half up to at most [decimals] places, without trailing zeros or an exponent: `2.5`, `-3`, `0.125`. */
expect fun plainNumber(value: Double, decimals: Int): String

/** The pointer shown over something that can be dragged to move it. */
expect val MovePointer: PointerIcon
