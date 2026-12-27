package com.isycat.cardstudio.kit.platform

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import toolkit.files.FilePath

/** Puts [text] on the clipboard. */
expect fun copyText(text: String)

/**
 * What a paste or a drop brought, the first the platform found of: [files] on the computer, [pictures] by a file name
 * each (a page is given what a file holds, not where it is), or [text].
 */
class Received(val files: List<FilePath> = emptyList(), val pictures: Map<String, ByteArray> = emptyMap(), val text: String? = null) {
    val isEmpty: Boolean get() = files.isEmpty() && pictures.isEmpty() && text == null
}

/**
 * What the clipboard holds, or null when it can't be read at once: a browser sends the page what's pasted in an event
 * after the key ([ReceivesTransfers]).
 */
expect fun clipboardContents(): Received?

/** Whether the browser sends what's pasted by itself, so the paste key is left to it. */
expect val pasteArrivesByItself: Boolean

/**
 * [content], which, while [enabled], takes pictures and card files dropped on it: they go to [drop], and it's outlined while they are over it.
 * In a browser, which sends both to the page, it takes pictures dropped anywhere on the page while its document shows, and
 * leaves other files to the program; what's pasted outside a text field goes to [paste].
 */
@Composable
expect fun ReceivesTransfers(
    enabled: Boolean,
    drop: (Received) -> Unit,
    paste: (Received) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
)
