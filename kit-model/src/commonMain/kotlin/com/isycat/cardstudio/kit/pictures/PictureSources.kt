package com.isycat.cardstudio.kit.pictures

import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.cardstudio.kit.io.isAbsolutePath
import com.isycat.cardstudio.kit.io.localFile
import com.isycat.cardstudio.kit.io.wholePath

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

    /** [source] as the card stores it: the file's whole path. */
    fun pathFor(source: LocalFile): String = wholePath(source)

    /** The file a stored [path] points at, reading relative paths from [cardDir]; null when it isn't a file ([isFile]). */
    fun fileFor(path: String, cardDir: LocalFile?): LocalFile? {
        if (!isFile(path)) return null
        return if (isWhole(path) || cardDir == null) localFile(path) else localFile(cardDir, path)
    }

    /** A whole path on any system (`C:\art\x.png`, `\\server\x.png`, `/home/x.png`), not one relative to a folder. */
    protected fun isWhole(path: String): Boolean = isAbsolutePath(path) || WHOLE.containsMatchIn(path)

    private companion object {
        val WHOLE = Regex("""^([A-Za-z]:[\\/]|[\\/])""")
    }
}
