package com.isycat.cardstudio.modules.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import com.isycat.cardstudio.modules.DocumentFacts
import com.isycat.cardstudio.modules.HistoryFacts
import com.isycat.cardstudio.modules.MenuFacts
import com.isycat.cardstudio.modules.OpenedDocument
import com.isycat.cardstudio.modules.Still
import com.isycat.cardstudio.modules.ViewInput
import com.isycat.cardstudio.modules.ViewPicture
import com.isycat.cardstudio.modules.ViewPlace
import com.isycat.cardstudio.modules.ViewSize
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
import toolkit.ui.LocalTextFocus
import toolkit.ui.MenuItem
import toolkit.ui.PopupPlaces
import toolkit.ui.Theme

/** A document of the module's that the program shows in a tab, as [id]. It tells the program of each change. */
internal class ServedDocument(val id: Long, val document: EditorDocument, private val context: ProgramContext) {
    /** Its view: a picture in a program's window, an element in a page. */
    private var view: ModuleView? = null
    private var drawn: DrawnView? = null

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
        val new = moduleView(parent, place) { Content(page = true) }
        view = new
        return new.id
    }

    /** The pointer's shape over the view drawn, by its name. */
    private var pointer by mutableStateOf("default")

    /** What shows in the view drawn. The ground under it is the program's. */
    private fun drawn(): DrawnView = drawn ?: drawnView(context.scope, { pointer = it }) { Content(page = false) }.also { drawn = it }

    suspend fun picture(size: ViewSize, after: Long): ViewPicture = drawn().picture(size, after)

    fun input(events: List<ViewInput>) = events.forEach(drawn()::input)

    fun focused(focused: Boolean) = drawn().focused(focused)

    fun focus() {
        view?.focus()
        document.takeKeyboard()
    }

    fun close() {
        following.forEach { it.cancel() }
        view?.close()
        drawn?.close()
        document.close()
    }

    /** What the view shows, drawn again as it was last. */
    private var picture: GraphicsLayer? = null

    suspend fun still(): Still? {
        val drawn = picture?.takeIf { it.size.width > 0 && it.size.height > 0 }?.toImageBitmap()?.asSkiaBitmap() ?: return null
        val pixels = drawn.readPixels(ImageInfo(drawn.width, drawn.height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)) ?: return null
        return Still(drawn.width, drawn.height, pixels)
    }

    /** Leaves [key] to the program; whether the view is done with it. */
    private fun leave(key: KeyChord): Boolean {
        if (view?.leaves(key) == true) return false
        context.post { key(id, key) }
        return true
    }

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

    /** Tells the program of the pointer's shape and of a field being typed in, which is asked again on every [turned]. */
    @Composable
    private fun Tells(turned: Channel<Unit>) {
        val text = LocalTextFocus.current
        var typing by remember { mutableStateOf(false) }
        LaunchedEffect(text) {
            turned.consumeEach {
                // The field takes the window's text keys as it hears of its focus, which can be after this does.
                withFrameNanos { }
                typing = text?.typing == true
            }
        }
        LaunchedEffect(Unit) {
            snapshotFlow { pointer to typing }.collect { (pointer, typing) -> context.post { viewed(id, pointer, typing) } }
        }
    }

    @Composable
    private fun Content(page: Boolean) {
        val failures = remember { CommandFailures { message, failure -> context.log.error(message, failure) } }
        CompositionLocalProvider(
            LocalInterfaceSize provides interfaceSize,
            LocalPopupPlaces provides remember { PopupPlaces() },
            LocalCommandFailures provides failures,
            LocalDocumentShown provides shown,
        ) {
            EditorTheme {
                val turned = remember { Channel<Unit>(Channel.CONFLATED) }
                if (!page) Tells(turned)
                val ground = if (page) Modifier.kept().background(Theme.colors.window) else Modifier
                Box(
                    Modifier.fillMaxSize().then(ground).onFocusEvent {
                        turned.trySend(Unit)
                    }.leavesKeys(document, ::leave) { view?.focus() },
                ) {
                    document.Content(Modifier.fillMaxSize())
                }
            }
        }
    }
}

/** An element of a page that shows a document over the program's own. */
internal interface ModuleView {
    /** What the program places it by. */
    val id: Long

    /** Gives it the keyboard. */
    fun focus()

    /** Leaves [key] to the program by a way of its own; false where it has none. */
    fun leaves(key: KeyChord): Boolean

    /** The document closed. */
    fun close()

    /** Its place was given to another. */
    fun lost()
}

/** A page's view of [content] in [parent] at [place]. */
internal expect fun moduleView(parent: Long, place: ViewPlace, content: @Composable () -> Unit): ModuleView

/** A document drawn off the screen, which the program shows in its own window. */
internal interface DrawnView {
    /** The view at [size] once it is another picture than [after]; the pixels stay as they are until it is asked for again. */
    suspend fun picture(size: ViewSize, after: Long): ViewPicture

    fun input(input: ViewInput)

    /** Whether it has the keyboard. */
    fun focused(focused: Boolean)

    fun close()
}

/** [content] drawn off the screen on the interface's thread, which [scope] runs on. [pointer] hears the pointer's shape over it. */
internal expect fun drawnView(scope: CoroutineScope, pointer: (String) -> Unit, content: @Composable () -> Unit): DrawnView

/**
 * Has what reads state outside a composition hear of its changes, which Compose does itself only once it has a window.
 * [scope] is the interface's thread's.
 */
internal fun tellSnapshotChanges(scope: CoroutineScope) {
    val changed = Channel<Unit>(Channel.CONFLATED)
    Snapshot.registerGlobalWriteObserver { changed.trySend(Unit) }
    scope.launch { changed.consumeEach { Snapshot.sendApplyNotifications() } }
}
