package com.isycat.cardstudio.modules.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import com.isycat.cardstudio.modules.DocumentFacts
import com.isycat.cardstudio.modules.HistoryFacts
import com.isycat.cardstudio.modules.MenuFacts
import com.isycat.cardstudio.modules.OpenedDocument
import com.isycat.cardstudio.modules.Still
import com.isycat.cardstudio.modules.ViewPlace
import com.isycat.cardstudio.modules.sameAs
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.extension.LocalDocumentShown
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import toolkit.appshell.keys.KeyChord
import toolkit.ui.CommandFailures
import toolkit.ui.EditorTheme
import toolkit.ui.LocalCommandFailures
import toolkit.ui.LocalInterfaceSize
import toolkit.ui.LocalPopupPlaces
import toolkit.ui.MenuItem
import toolkit.ui.PopupPlaces
import toolkit.ui.Theme

/** A document of the module's that the program shows in a tab, as [id]. It tells the program of each change. */
internal class ServedDocument(val id: Long, val document: EditorDocument, private val context: ProgramContext) {
    private var view: ModuleView? = null

    /** Whether its tab is in front. */
    var shown by mutableStateOf(false)

    /** The menu as the program has it. */
    private var menu: List<MenuItem> = document.commands()

    private val following: List<Job> = listOf(
        context.scope.launch {
            snapshotFlow { facts() }.drop(1).collect { state -> context.post { changed(id, state) } }
        },
        context.scope.launch {
            snapshotFlow { document.commands() }.collect { now ->
                val same = now.facts().sameAs(menu.facts())
                menu = now
                if (!same) context.post { menuChanged(id, now.facts()) }
            }
        },
    )

    fun opened() = OpenedDocument(
        id,
        facts(),
        menu.facts(),
        taken = document.snapshot() != null,
        copied = document.crashCopy() != null,
        document.editor,
        document.icon,
        document.dropPatterns,
    )

    private fun facts() = DocumentFacts(
        document.file?.text,
        document.untitled,
        document.title,
        document.tip,
        document.dirty,
        document.undo?.run {
            HistoryFacts(savedAt, history.map { it.name }, future.map { it.name }, undoLabel, redoLabel, canUndo, canRedo)
        },
    )

    private fun List<MenuItem>.facts(): List<MenuFacts> = map {
        MenuFacts(
            it.label, it.shortcut, it.icon, it.enabled, it.checked, it.children?.facts(),
            it.searchAs, it.tip, it.detail, it.header, it.deletes,
        )
    }

    /** Tells the program what the document is now, changed or not. */
    fun tell() {
        val now = facts()
        context.post { changed(id, now) }
    }

    fun choose(path: List<Int>) {
        var entries: List<MenuItem>? = menu
        var chosen: MenuItem? = null
        for (place in path) {
            chosen = entries?.getOrNull(place)
            entries = chosen?.children
        }
        chosen?.takeIf { it.enabled }?.action?.invoke()
    }

    fun view(parent: Long, place: ViewPlace): Long {
        view?.lost()
        val new = moduleView(parent, place) { Content() }
        view = new
        return new.id
    }

    fun focus() {
        view?.focus()
        document.takeKeyboard()
    }

    fun close() {
        following.forEach { it.cancel() }
        view?.close()
        document.close()
    }

    /** What the view shows, drawn again as it was last. */
    private var picture: GraphicsLayer? = null

    suspend fun still(): Still? {
        val drawn = picture?.takeIf { it.size.width > 0 && it.size.height > 0 }?.toImageBitmap()?.asSkiaBitmap() ?: return null
        val pixels = drawn.readPixels(ImageInfo(drawn.width, drawn.height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)) ?: return null
        return Still(drawn.width, drawn.height, pixels)
    }

    private fun press(key: KeyChord): Boolean = view?.leaves(key) { context.post { key(id, it) } } == true

    /** Keeps what is drawn in [picture]. */
    @Composable
    private fun Modifier.kept(): Modifier {
        val layer = rememberGraphicsLayer()
        DisposableEffect(layer) {
            picture = layer
            onDispose { if (picture === layer) picture = null }
        }
        return drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }
    }

    @Composable
    private fun Content() {
        val failures = remember { CommandFailures { message, failure -> context.log.error(message, failure) } }
        CompositionLocalProvider(
            LocalInterfaceSize provides interfaceSize,
            LocalPopupPlaces provides remember { PopupPlaces() },
            LocalCommandFailures provides failures,
            LocalDocumentShown provides shown,
        ) {
            EditorTheme {
                Box(Modifier.fillMaxSize().kept().background(Theme.colors.window).leavesKeys(document, ::press) { view?.focus() }) {
                    document.Content(Modifier.fillMaxSize())
                }
            }
        }
    }
}

/** A window, or an element of a page, that shows a document inside the program's. */
internal interface ModuleView {
    /** What the program places it by. */
    val id: Long

    /** Gives it the keyboard. */
    fun focus()

    /** Leaves [key] to the program, which hears it by [tell], where the view has no way of its own; whether the view is done with it. */
    fun leaves(key: KeyChord, tell: (KeyChord) -> Unit): Boolean {
        tell(key)
        return true
    }

    /** The document closed. */
    fun close()

    /** The system closed the window. */
    fun lost()
}

/** A view of [content] in [parent] at [place]. */
internal expect fun moduleView(parent: Long, place: ViewPlace, content: @Composable () -> Unit): ModuleView

/**
 * Has what reads state outside a composition hear of its changes, which Compose does itself only once it has a window.
 * [scope] is the interface's thread's.
 */
internal fun tellSnapshotChanges(scope: CoroutineScope) {
    val changed = Channel<Unit>(Channel.CONFLATED)
    Snapshot.registerGlobalWriteObserver { changed.trySend(Unit) }
    scope.launch { changed.consumeEach { Snapshot.sendApplyNotifications() } }
}
