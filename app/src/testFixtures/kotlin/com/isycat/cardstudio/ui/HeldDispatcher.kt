package com.isycat.cardstudio.ui

import kotlinx.coroutines.CoroutineDispatcher
import java.lang.Runnable
import kotlin.coroutines.CoroutineContext

/** Keeps what's launched on it without running it, to look at the app while that work is still going. */
class HeldDispatcher : CoroutineDispatcher() {
    val queued = mutableListOf<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        queued += block
    }
}
