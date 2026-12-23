package com.isycat.cardstudio.kit.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.KeyEvent
import com.isycat.cardstudio.generator.GeneratorCard
import com.isycat.cardstudio.generator.GeneratorHistory
import com.isycat.cardstudio.generator.GeneratorHost
import com.isycat.cardstudio.generator.GeneratorMenuItem
import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.compose.ui.FileTypeFilter

/** What a card editor tab keeps while cardSTUDIO runs: its [host], the editor's [actions], its menu and its shortcuts. */
interface CardEditorSession<C : Any> {
    val host: GeneratorHost
    val actions: CardActions<C>
    val menuItems: List<GeneratorMenuItem>

    fun onKeyEvent(event: KeyEvent): Boolean
}

/**
 * A card editor tab built on a [CardEditorSession]. The session is made by [newSession] the first time the tab is shown
 * (when the shell gives the plugin's folder) and kept while other tabs are open. A card link ([openLink], read by
 * [decode]) that arrives before then is opened once the session exists. The menu, shortcuts, undo and documents are the
 * session's.
 */
abstract class SessionGenerator<C : Any, S : CardEditorSession<C>>(
    private val newSession: (GeneratorHost) -> S,
    private val decode: (String) -> C,
) : CardEditorGenerator {
    /** The tab's session, once the tab has been shown. */
    var session by mutableStateOf<S?>(null)
        private set

    // A card from a link, until the session exists to open it.
    private var linked: C? = null

    /** Shows [content] once the files the editor starts with are ready (on the web, fetched). */
    @Composable
    protected abstract fun WhenReady(content: @Composable () -> Unit)

    /** The editor's screen for [session]. */
    @Composable
    protected abstract fun Screen(session: S)

    @Composable
    final override fun Content(host: GeneratorHost) {
        WhenReady {
            val shown = remember(host) { sessionFor(host) }
            LaunchedEffect(shown) {
                linked?.let(shown.actions::openLinked)
                linked = null
            }
            Screen(shown)
        }
    }

    // The session for [host], made now if the tab hasn't been shown yet: a card file can arrive before it is.
    private fun sessionFor(host: GeneratorHost): S = session?.takeIf { it.host === host } ?: newSession(host).also { session = it }

    final override val cardFileExtensions: List<String> get() = cardFiles.extensions

    /** The game's own card files, as [CardActions] names them, for the shell: known before the tab is first shown. */
    protected abstract val cardFiles: FileTypeFilter

    final override fun openCardFile(file: LocalFile, host: GeneratorHost): Boolean {
        sessionFor(host).actions.openFile(file)
        return true
    }

    final override suspend fun sheetCards(file: LocalFile, host: GeneratorHost): List<GeneratorCard> =
        sessionFor(host).actions.sheetCards(file)

    final override fun openLink(card: String): Boolean {
        val opened = runCatching { decode(card) }.getOrNull() ?: return false
        val shown = session
        if (shown != null) shown.actions.openLinked(opened) else linked = opened
        return true
    }

    final override fun onKeyEvent(event: KeyEvent): Boolean = session?.onKeyEvent(event) ?: false

    final override val menuItems: List<GeneratorMenuItem> get() = session?.menuItems.orEmpty()

    final override val history: GeneratorHistory? get() = session?.actions?.history

    final override val cardActions: CardActions<*>? get() = session?.actions
}
