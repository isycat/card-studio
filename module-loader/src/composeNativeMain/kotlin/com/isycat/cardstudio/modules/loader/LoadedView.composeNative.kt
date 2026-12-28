package com.isycat.cardstudio.modules.loader

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.util.DesktopNativeMainThread
import com.isycat.cardstudio.modules.ChildWindow
import com.isycat.cardstudio.modules.ViewPlace
import com.isycat.editormodule.extension.LocalDocumentShown
import com.isycat.editormodule.frame.DocumentAction
import com.isycat.editormodule.frame.DocumentService
import com.isycat.editormodule.frame.DocumentState
import com.isycat.editormodule.frame.EditorBounds
import com.isycat.editormodule.frame.EmbeddedDocument
import com.isycat.editormodule.frame.EmbeddedKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import toolkit.appshell.keys.KeyChord
import toolkit.files.FilePath

@Composable
internal actual fun LoadedView(document: LoadedDocument, modifier: Modifier) {
    val front = LocalDocumentShown.current
    DisposableEffect(document, front) {
        document.inFront = front
        onDispose { document.inFront = false }
    }
    var view by remember(document) { mutableStateOf(document.view as EmbeddedDocument?) }
    LaunchedEffect(document) {
        if (view == null) view = ViewWindow(document).open().also { document.view = it }
    }
    view?.Content(modifier) ?: Box(modifier)
}

/**
 * The module's window for [document], placed and given its keys by the host's own view of an editor in another runtime
 * (EmbeddedDocument). The document's state and saving are not asked here: LoadedDocument has them.
 */
private class ViewWindow(private val document: LoadedDocument) : DocumentService {
    private var window = 0uL

    suspend fun open(): EmbeddedDocument {
        val view = EmbeddedDocument.open(this, document.file ?: FilePath.of(document.title), null, document.context.scope, document::failed)
        document.whenClosed(view::close)
        return view
    }

    override suspend fun open(file: String, directory: String?): Long = 0

    override suspend fun place(handle: Long, bounds: EditorBounds?) {
        if (bounds == null) {
            if (window == 0uL) return
            // Hidden under a menu or a dialog, and not behind another tab: a picture of it stays.
            if (document.inFront) document.holdStill()
            ChildWindow.hide(window)
            document.ask { shown(it, false) }
            return
        }
        val place = ViewPlace(bounds.x, bounds.y, bounds.width, bounds.height)
        if (window == 0uL || !ChildWindow.place(window, bounds.parent, place)) {
            window = document.answer { view(it, bounds.parent, place) }.toULong()
            ChildWindow.place(window, bounds.parent, place)
        }
        document.dropStill()
        document.ask { shown(it, true) }
    }

    override suspend fun state(handle: Long, awaitChange: Boolean): DocumentState =
        if (awaitChange) awaitCancellation() else DocumentState("", false, -1, emptyList(), emptyList(), "", "")

    override suspend fun act(handle: Long, action: DocumentAction, depth: Int): String? = null

    override suspend fun nextKey(handle: Long): EmbeddedKey? = document.keys.receiveCatching().getOrNull()?.embedded()

    private fun KeyChord.embedded() = EmbeddedKey(key, control, shift, alt, macControl, doubleTap = doubleTap)

    override suspend fun close(handle: Long) {
        // The module closes the window with the document.
        if (window != 0uL) ChildWindow.hide(window)
    }
}

internal actual val interfaceThread: CoroutineDispatcher get() = DesktopNativeMainThread.dispatcher
