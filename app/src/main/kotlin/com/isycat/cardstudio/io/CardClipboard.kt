package com.isycat.cardstudio.io

import com.isycat.cardstudio.Card
import java.awt.Toolkit
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.ClipboardOwner
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException

/**
 * Cards copied with Ctrl+C. They go on the system clipboard too, with the first card's picture for other apps to paste,
 * so copying anything else, here or elsewhere, replaces them as it would in any app. Where there's no system clipboard
 * (headless), they're kept here alone.
 */
class CardClipboard(private val system: () -> Clipboard? = ::systemClipboard) {
    private var copied: CopiedCards? = null

    fun copy(cards: List<Card>) {
        val contents = CopiedCards(cards)
        copied = contents
        runCatching { system()?.setContents(contents, contents) }
    }

    /** The cards copied last, while they're still what's on the clipboard; null once something else has been copied. */
    fun cards(): List<Card>? {
        val contents = copied ?: return null
        val clipboard = system() ?: return contents.cards
        return contents.cards.takeIf { runCatching { clipboard.isDataFlavorAvailable(CopiedCards.FLAVOR) }.getOrDefault(false) }
    }
}

private fun systemClipboard(): Clipboard? = runCatching { Toolkit.getDefaultToolkit().systemClipboard }.getOrNull()

/** Copied cards as clipboard contents: the cards themselves within this app, and the first card's picture for others. */
private class CopiedCards(val cards: List<Card>) :
    Transferable,
    ClipboardOwner {
    private val picture = cards.firstOrNull()?.layers?.firstOrNull()?.image?.image

    override fun getTransferDataFlavors(): Array<DataFlavor> = listOfNotNull(FLAVOR, picture?.let { DataFlavor.imageFlavor }).toTypedArray()

    override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavor in transferDataFlavors

    override fun getTransferData(flavor: DataFlavor): Any = when {
        flavor == FLAVOR -> cards
        flavor == DataFlavor.imageFlavor && picture != null -> picture
        else -> throw UnsupportedFlavorException(flavor)
    }

    override fun lostOwnership(clipboard: Clipboard?, contents: Transferable?) = Unit

    companion object {
        val FLAVOR = DataFlavor("${DataFlavor.javaJVMLocalObjectMimeType};class=java.util.List", "cardSTUDIO cards")
    }
}
