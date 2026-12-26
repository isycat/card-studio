@file:OptIn(ExperimentalWasmJsInterop::class)
@file:Suppress("UnusedParameter") // The js() helpers' parameters are read by their JavaScript.

package com.isycat.cardstudio.kit.platform

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.ui.TextFieldFocus
import com.isycat.compose.ditto.Ditto
import com.isycat.editormodule.extension.LocalDocumentShown
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import org.khronos.webgl.Int8Array
import org.khronos.webgl.toByteArray
import kotlin.js.Promise

actual fun copyText(text: String): Unit = js("{ navigator.clipboard.writeText(text); }")

// The browser hands a page what's pasted in a paste event, not on request: see ReceivesTransfers.
actual fun clipboardContents(): Received? = null

actual val pasteArrivesByItself: Boolean get() = true

@Composable
actual fun ReceivesTransfers(
    drop: (Received) -> Unit,
    paste: (Received) -> Unit,
    modifier: Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val drops by rememberUpdatedState(drop)
    val pastes by rememberUpdatedState(paste)
    var hovering by remember { mutableStateOf(false) }
    // An editor kept behind another tab takes nothing.
    if (LocalDocumentShown.current) {
        DisposableEffect(Unit) {
            val target = PageTransfers.Target({ drops(it) }, { pastes(it) }, { hovering = it })
            PageTransfers.targets += target
            onDispose { PageTransfers.targets -= target }
        }
    }
    Box(if (hovering) modifier.border(2.dp, Ditto.colors.primary) else modifier, content = content)
}

/**
 * Files dropped on the page, and what's pasted in it, while a card's editor is on screen: the newest such editor takes
 * them. A paste into a text field is the field's own.
 */
private object PageTransfers {
    class Target(val drop: (Received) -> Unit, val paste: (Received) -> Unit, val hovering: (Boolean) -> Unit)

    val targets = mutableListOf<Target>()

    init {
        listen("paste") { event ->
            val target = targets.lastOrNull()
            val transfer = clipboardDataOf(event)
            // A paste into one of the kit's text fields is the field's own. Not told by the page's focused element: that's
            // Compose's own hidden text area whenever a key is pressed, in a text field or not.
            if (target != null && transfer != null && !TextFieldFocus.held) {
                preventDefault(event)
                receiveTransfer(transfer, target.paste)
            }
        }
        // Files, or a picture or link dragged from another page, may be dropped: the browser only drops where a drag
        // over was accepted.
        listen("dragover") { event ->
            val target = targets.lastOrNull()
            if (target != null && carriesDroppable(event)) {
                preventDefault(event)
                copyOnDrop(event)
                target.hovering(true)
            }
        }
        listen("dragleave") { event -> if (leavesPage(event)) targets.lastOrNull()?.hovering(false) }
        listen("drop") { event ->
            val target = targets.lastOrNull()
            val transfer = dataTransferOf(event)
            if (target != null && transfer != null && carriesDroppable(event)) {
                preventDefault(event)
                target.hovering(false)
                receiveTransfer(transfer, target.drop, dropped = true)
            }
        }
    }
}

private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/**
 * What a drop's or a paste's [transfer] brought, handed to [use] once its files are read: the files, else its text. A
 * picture [dropped] from another page brings its address; so does a paste of one with no text.
 */
private fun receiveTransfer(transfer: JsAny, use: (Received) -> Unit, dropped: Boolean = false) {
    val files = (0 until fileCount(transfer)).map { fileAt(transfer, it) }
    val text = when {
        dropped -> pictureAddressOf(transfer).ifEmpty { textOf(transfer) }
        else -> textOf(transfer).ifEmpty { pictureAddressOf(transfer) }
    }.takeIf { it.isNotEmpty() }
    if (files.isEmpty()) return use(Received(text = text))
    scope.launch {
        val read = files.associate { file -> nameOf(file) to readFile(file).await<Int8Array>().toByteArray() }
        use(Received(pictures = read))
    }
}

private fun fileCount(transfer: JsAny): Int = js("transfer.files ? transfer.files.length : 0")

private fun fileAt(transfer: JsAny, i: Int): JsAny = js("transfer.files[i]")

private fun textOf(transfer: JsAny): String = js("transfer.getData('text/plain') || ''")

// A picture dragged from a page carries the page's HTML for it, its <img>'s web address first; a link carries its address.
private fun pictureAddressOf(transfer: JsAny): String = js(
    """(() => {
        const html = transfer.getData('text/html') || '';
        if (html) {
            const img = new DOMParser().parseFromString(html, 'text/html').querySelector('img[src]');
            const src = img && img.getAttribute('src');
            if (src && /^https?:\/\//i.test(src)) return src;
        }
        const uris = (transfer.getData('text/uri-list') || '').split(/\r?\n/).filter((l) => l && !l.startsWith('#'));
        return uris.length ? uris[0] : '';
    })()""",
)

private fun nameOf(file: JsAny): String = js("file.name")

private fun readFile(file: JsAny): Promise<Int8Array> = js("file.arrayBuffer().then((b) => new Int8Array(b))")

// Heard first, as the page's own handlers come after: a drop the page takes isn't handed to Compose as well.
private fun listen(type: String, handler: (JsAny) -> Unit): Unit = js(
    "{ window.addEventListener(type, (e) => { handler(e); if (e.defaultPrevented && type === 'drop') e.stopPropagation(); }, true); }",
)

private fun dataTransferOf(event: JsAny): JsAny? = js("event.dataTransfer")

private fun carriesDroppable(event: JsAny): Boolean =
    js("!!event.dataTransfer && [...event.dataTransfer.types].some((t) => t === 'Files' || t === 'text/uri-list' || t === 'text/html')")

// A file dropped is copied in, as the drag's source offers.
private fun copyOnDrop(event: JsAny): Unit = js("{ event.dataTransfer.dropEffect = 'copy'; }")

// Leaving for somewhere outside the page: no element to go to.
private fun leavesPage(event: JsAny): Boolean = js("!event.relatedTarget")

private fun clipboardDataOf(event: JsAny): JsAny? = js("event.clipboardData")

private fun preventDefault(event: JsAny): Unit = js("{ event.preventDefault(); }")
