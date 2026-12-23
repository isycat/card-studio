package com.isycat.cardstudio.kit.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.isycat.cardstudio.kit.platform.PageWork
import com.isycat.cardstudio.kit.platform.oneThread
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * [content] at once on the desktop. Where the app has one thread ([oneThread]), first laid out in a frame of its own,
 * after those that asked before it: a whole editor laid out in one frame holds the page up for several.
 */
@Composable
fun LaidOutInTurn(content: @Composable () -> Unit) = LaidOutInTurn(oneThread, content)

/**
 * [content] at once, but in a frame of its own ([LaidOutInTurn]) on a screen that's being made ready out of sight: there
 * nobody waits for it, so it can come in smaller pieces than a screen that's on show.
 */
@Composable
internal fun LaidOutAloneOutOfSight(content: @Composable () -> Unit) = LaidOutInTurn(oneThread && PageWork.isInBackground, content)

@Composable
private fun LaidOutInTurn(waits: Boolean, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(!waits) }
    if (!shown) {
        LaunchedEffect(Unit) {
            inTurn {}
            shown = true
        }
        return
    }
    content()
}

/** Runs [atFrame] as a frame starts, one that nothing else has asked for this way, after those that asked before it. */
internal suspend fun inTurn(atFrame: () -> Unit) = PageWork.during {
    turns.withLock {
        PageWork.giveWay()
        withFrameNanos { atFrame() }
    }
}

// Held for a frame by each in turn, in the order they asked.
private val turns = Mutex()
