package com.isycat.cardstudio.kit.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.isycat.cardstudio.kit.platform.PageWork
import com.isycat.cardstudio.kit.platform.singleThread
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext

/**
 * Renders a card editor's scenes on one dedicated thread and publishes the newest on the main thread.
 *
 * [render] turns a key (the card, plus anything else the drawing depends on) into a scene. It runs only on the scene
 * thread ([dispatcher], named [threadName]): text layout and picture decoding aren't thread-safe, so the preview,
 * exports and thumbnails all use that thread. [prepare] does a key's longest work before it's rendered, there too, and
 * may pause so the browser's one thread can draw (the kit's `pause`); [render] finds it done.
 */
class SceneBuilder<K : Any, S : Any>(threadName: String, private val prepare: suspend (K) -> Unit, private val render: (K) -> S) {
    constructor(threadName: String, render: (K) -> S) : this(threadName, prepare = {}, render)

    /** The scene thread. Pass it where a kit component reads pictures (thumbnails). */
    val dispatcher: CoroutineDispatcher by lazy { singleThread(threadName) }

    /** The newest scene, or null before the first is rendered or while there's no key. Set on the main thread. */
    var scene by mutableStateOf<S?>(null)
        private set

    /** True from a change until its scene is published. */
    var busy by mutableStateOf(false)
        private set

    /**
     * Renders a scene for each change to [key] or [version] (for example pictures loaded) until cancelled. A change is
     * rendered as soon as the scene thread is free: changes made while a scene renders are folded into one, the newest,
     * rendered next. So a drag redraws the card as fast as it can be rendered, and no scene is rendered that's out of
     * date before it starts. The previous scene stays published while the next one renders.
     */
    suspend fun follow(key: () -> K?, version: () -> Any? = { null }) = withContext(Dispatchers.Main) {
        // Counts changes, so a published scene clears [busy] only when no newer change is waiting.
        var changes = 0L
        snapshotFlow { key() to version() }
            .map { ++changes to it.first }
            .onEach { busy = true }
            .conflate()
            .collect { (change, current) ->
                scene = current?.let { rendered(it) { scene -> scene } }
                if (change == changes) busy = false
            }
    }

    /** Renders [key]'s scene on the scene thread and passes it to [use] there, for exports. */
    suspend fun <T> withScene(key: K, use: (S) -> T): T = rendered(key, use)

    private suspend fun <T> rendered(key: K, use: (S) -> T): T = PageWork.during {
        withContext(dispatcher) {
            prepare(key)
            use(render(key))
        }
    }
}
