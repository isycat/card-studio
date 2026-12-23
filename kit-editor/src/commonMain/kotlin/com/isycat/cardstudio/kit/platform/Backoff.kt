package com.isycat.cardstudio.kit.platform

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * How long to wait before trying again something that failed to arrive, as from the web app's site while its server
 * restarts: a second after the first failure, twice as long after each one after it, up to half a minute.
 */
object Backoff {
    const val LONGEST_WAIT_S = 30
    private const val DOUBLINGS = 5
    private const val SECOND_MS = 1_000L

    /** Seconds to wait after the [failures]th failure in a row: 1, 2, 4, 8, 16, then 30 from then on. */
    fun waitSeconds(failures: Int): Int = (1 shl (failures - 1).coerceIn(0, DOUBLINGS)).coerceAtMost(LONGEST_WAIT_S)

    /** What [attempt] gives, tried until it gives something without failing, with a [waitSeconds] wait after each failure. */
    suspend fun <T> retried(attempt: suspend () -> T): T {
        var failures = 0
        while (true) {
            try {
                return attempt()
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Throwable,
            ) {
                // A fetch fails any way the browser likes (a JavaScript error, mostly); each is worth another try, and
                // only the answer that comes in the end matters.
                delay(waitSeconds(++failures) * SECOND_MS)
            }
        }
    }
}
