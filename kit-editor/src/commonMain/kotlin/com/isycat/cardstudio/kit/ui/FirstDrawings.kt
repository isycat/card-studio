package com.isycat.cardstudio.kit.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.isycat.cardstudio.kit.platform.oneThread

/**
 * Which scene the preview shows. The first time a part is drawn, the graphics card's programs for it are compiled and its
 * pictures uploaded, on the thread that draws. With [inTurn] (where that's the app's one thread), a scene with parts
 * that haven't been drawn yet has each drawn first in a frame of its own, out of sight ([hidden]), and is shown after
 * that. The scene before it stays until then. A part is known by its id ([PreviewScene.drawings]).
 */
internal class FirstDrawings(private val inTurn: Boolean = oneThread) {
    /** A [scene]'s part to draw out of sight in this frame, by its place in [PreviewScene.drawings]. */
    class Hidden(private val scene: PreviewScene, private val index: Int) {
        fun draw(scope: DrawScope) = scene.drawPart(scope, index)
    }

    var hidden by mutableStateOf<Hidden?>(null)
        private set

    private val drawn = HashSet<String>()
    private var shown: PreviewScene? = null
    private var finished by mutableIntStateOf(0)

    /** The scene to show: [newest] once its parts have been drawn, and the last one shown until then. */
    fun of(newest: PreviewScene?): PreviewScene? {
        // Read so that the preview asks again when [draw] is done.
        finished
        if (ready(newest)) shown = newest
        return shown
    }

    /** Draws the parts of [newest] that haven't been, one a frame. */
    suspend fun draw(newest: PreviewScene?) {
        if (newest == null || ready(newest)) return
        try {
            newest.drawings.forEachIndexed { i, id ->
                if (id in drawn) return@forEachIndexed
                inTurn { hidden = Hidden(newest, i) }
                drawn += id
            }
            inTurn { hidden = null }
            finished++
        } finally {
            hidden = null
        }
    }

    private fun ready(scene: PreviewScene?) = !inTurn || scene == null || drawn.containsAll(scene.drawings)
}

/** The [FirstDrawings] of a preview whose newest scene is [newest]. */
@Composable
internal fun rememberFirstDrawings(newest: PreviewScene?): FirstDrawings {
    val drawings = remember { FirstDrawings() }
    LaunchedEffect(newest) { drawings.draw(newest) }
    return drawings
}
