package com.isycat.cardstudio.kit.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.awtTransferable
import com.isycat.cardstudio.kit.io.HostingSettings
import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO

actual fun copyText(text: String) = Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)

actual fun linkSite(): String? = HostingSettings.shared.site

actual fun clipboardContents(): (() -> Received?)? =
    runCatching { Toolkit.getDefaultToolkit().systemClipboard.getContents(null) }.getOrNull()?.let { contents -> { contents.received() } }

@OptIn(ExperimentalComposeUiApi::class)
actual fun receiveDrop(event: DragAndDropEvent, use: (read: () -> Received?) -> Unit) = use { event.awtTransferable.received() }

actual val pasteArrivesByItself: Boolean get() = false

// Drops arrive through Compose's drag and drop, and the paste key reads the clipboard (clipboardContents).
@Composable
actual fun ReceivePageTransfers(
    drop: (read: () -> Received?) -> Unit,
    paste: (read: () -> Received?) -> Unit,
    hovering: (Boolean) -> Unit,
) = Unit

/** What [this] holds, the first of: files, a picture (made a PNG), text. */
fun Transferable.received(): Received? = when {
    isDataFlavorSupported(DataFlavor.javaFileListFlavor) -> {
        @Suppress("UNCHECKED_CAST")
        Received(files = getTransferData(DataFlavor.javaFileListFlavor) as List<File>)
    }
    isDataFlavorSupported(DataFlavor.imageFlavor) -> Received(png = (getTransferData(DataFlavor.imageFlavor) as? Image)?.let(::png))
    isDataFlavorSupported(DataFlavor.stringFlavor) -> Received(text = getTransferData(DataFlavor.stringFlavor) as? String)
    else -> null
}

private fun png(image: Image): ByteArray = ByteArrayOutputStream().also { ImageIO.write(image.toBuffered(), "png", it) }.toByteArray()

private fun Image.toBuffered(): BufferedImage {
    if (this is BufferedImage) return this
    val copy = BufferedImage(getWidth(null), getHeight(null), BufferedImage.TYPE_INT_ARGB)
    copy.createGraphics().apply {
        drawImage(this@toBuffered, 0, 0, null)
        dispose()
    }
    return copy
}
