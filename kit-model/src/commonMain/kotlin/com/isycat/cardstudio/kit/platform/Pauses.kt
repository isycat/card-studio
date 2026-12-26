package com.isycat.cardstudio.kit.platform

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * Whether the app has one thread, which also draws the UI, as in the browser: work done there is split up, so the page
 * keeps drawing. On the desktop it goes to other threads whole.
 */
expect val oneThread: Boolean

/** Lets the page draw and take input before going on, where the app has [oneThread]; nothing elsewhere. */
expect suspend fun pause()

/** A [pause] to call after every small step: it pauses only when the steps since the last one took [PIECE] or more. */
fun pauseWhenDue(): suspend () -> Unit {
    var since = TimeSource.Monotonic.markNow()
    return {
        if (since.elapsedNow() >= PIECE) {
            pause()
            since = TimeSource.Monotonic.markNow()
        }
    }
}

private val PIECE = 5.milliseconds
