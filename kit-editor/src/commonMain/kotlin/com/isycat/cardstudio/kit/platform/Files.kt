package com.isycat.cardstudio.kit.platform

import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.compose.ui.FileTypeFilter

/** Shows [file] in the system's file manager, picked out where the system can. Fails with why when it can't. */
expect fun revealFile(file: LocalFile)

/**
 * Whether a picture can be a file the user sees in a folder and whose path they copy: on the desktop. The browser's
 * pictures aren't files of the user's, so what's done with files isn't offered there.
 */
expect val canShowFiles: Boolean

/**
 * Opens [file] with the program the system opens it with, as a double-click would. Fails with why when it can't. In
 * the browser, where a saved file is a download the browser shows, it does nothing.
 */
expect fun openWithSystem(file: LocalFile)

/** The platform's dialogs for choosing files to open and where to save. Each suspends while it's open. */
expect object FileDialogs {
    /** Asks for files to open, filtered by [filters] (the first is selected). Empty when cancelled. */
    suspend fun openFiles(
        title: String,
        directory: LocalFile? = null,
        filters: List<FileTypeFilter> = emptyList(),
        multiple: Boolean = false,
    ): List<LocalFile>

    /** Asks where to save, suggesting [fileName]. Null when cancelled. In the browser, it's a download of that name. */
    suspend fun saveFile(title: String, directory: LocalFile? = null, fileName: String? = null, filter: FileTypeFilter? = null): LocalFile?

    /** Asks for a folder. Null when cancelled, and always in the browser, which has no folders. */
    suspend fun pickFolder(title: String, directory: LocalFile? = null, okLabel: String? = null): LocalFile?
}

/**
 * Settings kept between runs, as strings by key. A desktop plugin keeps them in a properties file in its folder; the
 * browser keeps them in its local storage.
 */
interface PrefsStore {
    operator fun get(key: String): String?

    /** Sets [key] to [value], or forgets it with null, and keeps that. */
    operator fun set(key: String, value: String?)
}

/** Settings kept in [file], a properties file headed by [comment]. */
expect fun propertiesFile(file: LocalFile, comment: String): PrefsStore

/** Settings kept where the platform keeps a program's own, under [name]: the browser's local storage; memory elsewhere. */
expect fun platformPrefs(name: String): PrefsStore

/**
 * Keeps [pictures] (only in memory so far, by name) with the card saved as [cardFile], and returns the source each is
 * known by from now on. The desktop writes them into `<card name>-art` beside the card and names them by their whole
 * paths; the browser, which can't write beside a download, puts each in the card itself as a data URL.
 */
expect fun keepPictures(cardFile: LocalFile, pictures: Map<String, ByteArray>, wholePath: (LocalFile) -> String): Map<String, String>
