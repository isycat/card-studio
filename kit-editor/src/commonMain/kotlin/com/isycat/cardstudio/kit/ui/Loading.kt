package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.platform.Backoff
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.EmptyState
import com.isycat.compose.ditto.LoadingMark
import com.isycat.compose.ditto.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Something a screen needs before it can show (the card designs, fetched from the web app's site), tried until it
 * arrives. A failure, such as the site being out of reach while its server restarts, is tried again by itself after a
 * [Backoff] wait, or at once with [retry]. It never gives up, so the screen is never stuck.
 */
class Loading(private val load: suspend () -> Unit) {
    sealed interface State {
        data object Trying : State

        /** The last try failed with [problem]; the next is in [secondsLeft] seconds, or sooner with [retry]. */
        data class Failed(val problem: String, val secondsLeft: Int) : State

        data object Done : State
    }

    var state: State by mutableStateOf(State.Trying)
        private set

    private val now = Channel<Unit>(Channel.CONFLATED)

    /** Tries again at once, without waiting. */
    fun retry() {
        now.trySend(Unit)
    }

    /** Tries until it's done. */
    suspend fun run() {
        var failures = 0
        while (true) {
            state = State.Trying
            val problem = attempt() ?: break
            // A press while it was still trying asks for nothing more.
            now.tryReceive()
            var left = Backoff.waitSeconds(++failures)
            while (left > 0) {
                state = State.Failed(problem, left)
                if (withTimeoutOrNull(SECOND_MS) { now.receive() } != null) break
                left--
            }
        }
        state = State.Done
    }

    // Why it failed, or null when it didn't.
    private suspend fun attempt(): String? = try {
        load()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (
        @Suppress("TooGenericExceptionCaught") e: Throwable,
    ) {
        // A fetch fails any way the browser likes (a JavaScript error, mostly); each says why and is tried again.
        e.message?.takeIf { it.isNotBlank() } ?: "It couldn't be fetched"
    }

    private companion object {
        const val SECOND_MS = 1_000L
    }
}

/**
 * Shows [content] once [load] has succeeded, or at once when it's [done] already, with a sign of it loading until then.
 * A failure says why, with a Retry button and when it tries again by itself ([Loading]). [what] names what's loading,
 * as "the card designs". [key] is what's loaded: a new key loads anew.
 */
@Composable
fun WhenLoaded(what: String, key: Any?, done: Boolean, load: suspend () -> Unit, content: @Composable () -> Unit) {
    val loading = remember(key) { Loading(load) }
    if (done || loading.state == Loading.State.Done) {
        content()
        return
    }
    LaunchedEffect(loading) { loading.run() }
    LoadingSign(what, loading.state, loading::retry)
}

/** What [WhenLoaded] shows until it's done: [what] loading, or why it couldn't be and when it tries again. */
@Composable
internal fun LoadingSign(what: String, state: Loading.State, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(Ditto.colors.surfaceLowest), contentAlignment = Alignment.Center) {
        if (state is Loading.State.Failed) {
            EmptyState(
                "${what.replaceFirstChar { it.uppercase() }} couldn't be loaded",
                Modifier.widthIn(max = SIGN_WIDTH),
                "${state.problem.trimEnd('.')}. Trying again in ${state.secondsLeft} second${if (state.secondsLeft == 1) "" else "s"}.",
                "Retry",
                KitIcons.Offline,
                onRetry,
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LoadingMark(atOnce = true)
                Text("Loading $what…")
            }
        }
    }
}

private val SIGN_WIDTH = 420.dp
