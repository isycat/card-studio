package com.isycat.cardstudio.kit.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AppKit.NSBitmapImageFileType
import platform.AppKit.NSBitmapImageRep
import platform.AppKit.NSPasteboard
import platform.AppKit.NSPasteboardTypePNG
import platform.AppKit.NSPasteboardTypeTIFF
import platform.AppKit.representationUsingType
import platform.Foundation.NSData
import platform.posix.memcpy

internal actual fun clipboardPicture(): ByteArray? {
    val board = NSPasteboard.generalPasteboard
    val png = board.dataForType(NSPasteboardTypePNG)
        ?: board.dataForType(NSPasteboardTypeTIFF)?.let { NSBitmapImageRep.imageRepWithData(it) as? NSBitmapImageRep }
            ?.representationUsingType(NSBitmapImageFileType.NSBitmapImageFileTypePNG, emptyMap<Any?, Any>())
    return png?.copied()
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun NSData.copied(): ByteArray? {
    if (length == 0uL) return null
    val copy = ByteArray(length.toInt())
    copy.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return copy
}
