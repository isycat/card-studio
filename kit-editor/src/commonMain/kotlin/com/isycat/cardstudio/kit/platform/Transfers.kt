package com.isycat.cardstudio.kit.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.draganddrop.DragAndDropEvent
import com.isycat.cardstudio.kit.io.LocalFile

/** Puts [text] on the clipboard. Fails with why when it can't. */
expect fun copyText(text: String)

/**
 * The web app's address, which card links open ([com.isycat.cardstudio.kit.editor.CardLinks]): in the browser, the
 * page's own; on the desktop, the site this build was given, or null when it was given none (and there's no Copy link).
 */
expect fun linkSite(): String?

/**
 * What a paste or a drop brought, the first the platform found of: [files], a picture (as [png]), or [text]. A value is
 * null when the platform didn't offer that kind.
 */
class Received(val files: List<LocalFile>? = null, val png: ByteArray? = null, val text: String? = null)

/** A way to read what the clipboard holds, or null when it can't be read at all. Reading it may fail. */
expect fun clipboardContents(): (() -> Received?)?

/**
 * What [event] dropped, handed to [use] as a way to read it: at once on the desktop; in the browser once the dropped
 * files have been read, which takes a moment there. Reading may fail.
 */
expect fun receiveDrop(event: DragAndDropEvent, use: (read: () -> Received?) -> Unit)

/**
 * Whether what's pasted arrives by itself after the paste key, as the browser sends it, rather than being read from the
 * clipboard when asked, as on the desktop.
 */
expect val pasteArrivesByItself: Boolean

/**
 * Hands files dropped on the page to [drop], and what's pasted in it to [paste], while this is in the composition (the
 * newest first), telling [hovering] while files are dragged over the page: in the browser, which sends both to the page
 * itself. On the desktop it does nothing: drops arrive through Compose, and the paste key reads the clipboard.
 */
@Composable
expect fun ReceivePageTransfers(drop: (read: () -> Received?) -> Unit, paste: (read: () -> Received?) -> Unit, hovering: (Boolean) -> Unit)
