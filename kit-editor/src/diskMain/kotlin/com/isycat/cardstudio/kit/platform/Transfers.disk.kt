package com.isycat.cardstudio.kit.platform

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.isycat.compose.ditto.DropTarget
import com.isycat.compose.ditto.Dropped
import toolkit.files.FilePath
import toolkit.ui.SystemClipboard

actual fun copyText(text: String) = SystemClipboard.put(text)

actual val pasteArrivesByItself: Boolean get() = false

actual fun clipboardContents(): Received? {
    val files = SystemClipboard.files()
    if (files.isNotEmpty()) return Received(files = files)
    val picture = clipboardPicture()
    return if (picture != null) Received(pictures = mapOf(PASTED to picture)) else Received(text = SystemClipboard.text())
}

/** The picture on the clipboard (copied from a page or an image editor) as a file's bytes; null where it holds none. */
internal expect fun clipboardPicture(): ByteArray?

// The paste key asks for what's pasted itself ([clipboardContents]).
@Composable
actual fun ReceivesTransfers(
    enabled: Boolean,
    drop: (Received) -> Unit,
    paste: (Received) -> Unit,
    modifier: Modifier,
    content: @Composable BoxScope.() -> Unit,
) = DropTarget(
    does = { if (enabled) Dropped.Taken("Add to the card") else Dropped.Refused("A picture is being chosen") },
    onDrop = { files -> drop(Received(files = files.mapNotNull { file -> file.path?.let(FilePath::of) })) },
    modifier = modifier,
    content = content,
)

private const val PASTED = "pasted.png"
