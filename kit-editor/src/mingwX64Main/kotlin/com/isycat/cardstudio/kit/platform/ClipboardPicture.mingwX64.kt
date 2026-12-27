package com.isycat.cardstudio.kit.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readBytes
import platform.windows.CF_DIB
import platform.windows.CloseClipboard
import platform.windows.GetClipboardData
import platform.windows.GlobalLock
import platform.windows.GlobalSize
import platform.windows.GlobalUnlock
import platform.windows.OpenClipboard
import platform.windows.RegisterClipboardFormatW

/** Browsers and image editors put a PNG there, which keeps what's see-through; everything else a bitmap. */
@OptIn(ExperimentalForeignApi::class)
internal actual fun clipboardPicture(): ByteArray? {
    if (OpenClipboard(null) == 0) return null
    try {
        return held(RegisterClipboardFormatW("PNG")) ?: held(CF_DIB.toUInt())?.let(::bitmapFile)
    } finally {
        CloseClipboard()
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun held(format: UInt): ByteArray? {
    val data = GetClipboardData(format) ?: return null
    val at = GlobalLock(data) ?: return null
    try {
        return at.readBytes(GlobalSize(data).toInt())
    } finally {
        GlobalUnlock(data)
    }
}

/** [dib], a bitmap as the clipboard has it (its header, its colours, its pixels), as a .bmp file: a file header before it. */
private fun bitmapFile(dib: ByteArray): ByteArray? {
    if (dib.size < INFO_HEADER) return null
    fun int(at: Int) = (0..3).fold(0) { all, i -> all or ((dib[at + i].toInt() and BYTE) shl (i * Byte.SIZE_BITS)) }
    val header = int(0)
    val bits = int(BITS_AT) and SHORT
    // Three masks follow the oldest header where it says so; the later ones hold them.
    val masks = if (header == INFO_HEADER && int(COMPRESSION_AT) == BITFIELDS) MASKS else 0
    val colours = int(COLOURS_AT).takeIf { it != 0 } ?: if (bits <= Byte.SIZE_BITS) 1 shl bits else 0
    val file = ByteArray(FILE_HEADER + dib.size)
    fun put(at: Int, value: Int) {
        for (i in 0..3) file[at + i] = (value shr (i * Byte.SIZE_BITS)).toByte()
    }
    file[0] = 'B'.code.toByte()
    file[1] = 'M'.code.toByte()
    put(SIZE_AT, file.size)
    put(PIXELS_AT, FILE_HEADER + header + masks + colours * Int.SIZE_BYTES)
    dib.copyInto(file, FILE_HEADER)
    return file
}

private const val FILE_HEADER = 14
private const val SIZE_AT = 2
private const val PIXELS_AT = 10

// Where a BITMAPINFOHEADER has its fields.
private const val INFO_HEADER = 40
private const val BITS_AT = 14
private const val COMPRESSION_AT = 16
private const val COLOURS_AT = 32
private const val BITFIELDS = 3
private const val MASKS = 12

private const val BYTE = 0xFF
private const val SHORT = 0xFFFF
