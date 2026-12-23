package com.isycat.cardstudio.kit.io

/**
 * A file on the user's machine, as the card editors open and save them. On the desktop it is a [java.io.File] itself,
 * so desktop code goes on using files as it always has. In the browser, which has no folders to look in, it's a file the
 * user picked (its bytes came with it) or one to save, which writing hands to the browser to download.
 */
expect class LocalFile

/** The file's name, with its extension: `pikachu.ptcgcard`. */
expect val LocalFile.name: String

/** The file's name without its extension: `pikachu`. */
expect val LocalFile.nameWithoutExtension: String

/** Where the file is, as the user knows it: its whole path on the desktop, its name in the browser. */
expect val LocalFile.path: String

/** The folder the file is in; null in the browser, where a file has none. */
expect val LocalFile.parentFile: LocalFile?

/** Whether the file is there to read. */
expect val LocalFile.isFile: Boolean

/** Whether it's a folder. */
expect val LocalFile.isDirectory: Boolean

/** The file named by its whole path. */
expect val LocalFile.absoluteFile: LocalFile

/** The file's whole path. */
expect val LocalFile.absolutePath: String

/**
 * Whether a card can name the file by its whole path and read it again from there later: on the desktop. In the
 * browser a picked file has no path, so what's in it is kept instead.
 */
expect val LocalFile.hasWholePath: Boolean

expect fun LocalFile.readBytes(): ByteArray

/** The file's text, read as UTF-8. */
expect fun LocalFile.readText(): String

expect fun LocalFile.writeBytes(array: ByteArray)

/** Writes [text] as UTF-8. */
expect fun LocalFile.writeText(text: String)

/** Makes the folder, and any it's in. True when it was made. */
expect fun LocalFile.mkdirs(): Boolean

/**
 * Writes [bytes] to [file] through a temporary file beside it, so a failed write never leaves half a file. In the
 * browser it's written as any other.
 */
expect fun writeThroughTemp(file: LocalFile, bytes: ByteArray)
