package com.isycat.cardstudio.kit.pictures

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * The picture at [path] in the asset pack called [pack], from where the web app's packs are, tried until they can be
 * reached; null when the pack has no such picture. A computer keeps each one it fetched. What is on its way, and why nothing
 * comes, is in [SiteLoading].
 */
expect suspend fun sitePicture(pack: String, path: String): PictureFile?

/** Whether the packs' address is known: always in a page, and on a computer whose settings name it. */
expect val sitePacksKnown: Boolean

/** What is on its way from the packs, for an editor to say. */
object SiteLoading {
    /** [files] being fetched, and whether the packs can't be [reached] now. */
    data class State(val files: Int = 0, val reached: Boolean = true)

    private val now = MutableStateFlow(State())
    private val retries = MutableStateFlow(0)
    val state: StateFlow<State> = now.asStateFlow()

    /** Asks for what could not be fetched again at once. */
    fun retry() = retries.update { it + 1 }

    /** Waits for the next [retry]. */
    internal suspend fun retried() {
        val before = retries.value
        retries.first { it != before }
    }

    /**
     * What [fetched] waits for from the packs. Fails when they can't be reached, so that an export or a print does not wait
     * for a connection for ever.
     */
    suspend fun <T> needed(fetched: suspend () -> T): T = coroutineScope {
        val watch = launch {
            while (true) {
                state.first { !it.reached }
                retry()
                withTimeoutOrNull(PATIENCE) { state.first { it.reached } }
                    ?: error("The card frames can't be loaded: their storage can't be reached. Is this computer online?")
            }
        }
        try {
            fetched()
        } finally {
            watch.cancel()
        }
    }

    internal suspend fun <T> during(fetch: suspend () -> T): T {
        now.update { it.copy(files = it.files + 1) }
        try {
            return fetch()
        } finally {
            now.update { it.copy(files = it.files - 1) }
        }
    }

    internal fun reached(reached: Boolean) = now.update { it.copy(reached = reached) }

    private val PATIENCE = 8.seconds
}
