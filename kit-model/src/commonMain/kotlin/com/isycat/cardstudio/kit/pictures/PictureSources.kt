package com.isycat.cardstudio.kit.pictures

import toolkit.files.FilePath
import toolkit.files.shown

/**
 * How a card names its pictures in its file: by a file's whole path, so the card always says exactly where each picture
 * comes from and can read it again; by a path relative to the card's folder (written by hand, or kept by cards saved
 * before); or by a web address. A game whose cards also name pictures of their own kind (`library:…`) leaves those
 * out of [isFile].
 */
open class PictureSources {
    /** True when [path] names a file: not blank, not a web address, and not a picture kept in the card ([isEmbedded]). */
    open fun isFile(path: String): Boolean = path.isNotBlank() && !path.contains("://") && !isEmbedded(path)

    /**
     * True when [path] is a data URL (`data:image/png;base64,…`): the picture itself, kept in the card, as a card saved in
     * the browser keeps the pictures it was given.
     */
    fun isEmbedded(path: String): Boolean = path.startsWith("data:", ignoreCase = true)

    fun isWeb(path: String): Boolean = path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)

    /** [file] as the card stores it: its whole path, as the system writes it. */
    fun pathFor(file: FilePath): String = file.shown

    /** The file a stored [path] points at, reading relative paths from [folder]; null when it isn't a file ([isFile]). */
    fun fileFor(path: String, folder: FilePath?): FilePath? = when {
        !isFile(path) -> null
        isWhole(path) || folder == null -> FilePath.of(path)
        else -> folder.resolve(path)
    }

    /** [path] made whole, when it names a file relative to [folder]; any other source as it is. */
    fun wholePath(path: String, folder: FilePath): String =
        if (isFile(path) && !isWhole(path)) pathFor(folder.resolve(path)) else path

    /** A whole path on any system (`C:\art\x.png`, `\\server\x.png`, `/home/x.png`), not one relative to a folder. */
    private fun isWhole(path: String): Boolean = WHOLE.containsMatchIn(path)

    private companion object {
        val WHOLE = Regex("""^([A-Za-z]:[\\/]|[\\/])""")
    }
}
