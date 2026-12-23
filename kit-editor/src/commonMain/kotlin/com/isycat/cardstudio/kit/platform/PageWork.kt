package com.isycat.cardstudio.kit.platform

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * The work under way that a screen needs before it's whole: files fetched, pictures decoded, scenes rendered and first
 * drawings. A shell that makes a screen ready before it's shown waits for it to end ([settled]), and has it wait while
 * the page is in use ([inBackground]).
 */
object PageWork {
    private val running = MutableStateFlow(0)
    private val background = MutableStateFlow(false)
    private var used = TimeSource.Monotonic.markNow() - IN_USE

    /** Counts work begun outside a coroutine, until [end]. */
    fun begin() = running.update { it + 1 }

    /** Ends work counted by [begin]. */
    fun end() = running.update { it - 1 }

    /** Counts [work] while it runs. */
    suspend fun <T> during(work: suspend () -> T): T {
        begin()
        try {
            return work()
        } finally {
            end()
        }
    }

    /**
     * Waits until no work has been under way for a while: one piece's end often starts the next. The while is many short
     * waits, not one: a long task holds up the page's timers, and what it started must get its turn before the last.
     */
    suspend fun settled() {
        var quiet = 0
        while (quiet < QUIET_WAITS) {
            delay(QUIET_WAIT)
            quiet = if (running.value == 0) quiet + 1 else 0
        }
    }

    /** Whether the work under way is [inBackground]. */
    val isInBackground: Boolean get() = background.value

    /** Runs [block] with the work under way giving way to the user: it waits at each pause while the page is in use. */
    suspend fun <T> inBackground(block: suspend () -> T): T {
        background.value = true
        try {
            return block()
        } finally {
            background.value = false
        }
    }

    /** Told of each pointer move, press and key: the page is in use for a moment after it. */
    fun pageUsed() {
        used = TimeSource.Monotonic.markNow()
    }

    /** Waits while the page is in use and work is [inBackground]. */
    suspend fun giveWay() {
        while (background.value) {
            val left = IN_USE - used.elapsedNow()
            if (!left.isPositive()) return
            withTimeoutOrNull(left) { background.first { !it } }
        }
    }

    private val IN_USE get() = 300.milliseconds
    private val QUIET_WAIT get() = 50.milliseconds
    private const val QUIET_WAITS = 10
}
