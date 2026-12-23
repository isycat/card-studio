package com.isycat.cardstudio.kit.platform

import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.cardstudio.kit.io.name
import com.isycat.compose.ui.FileTypeFilter
import com.isycat.compose.web.BrowserFiles
import com.isycat.compose.web.BrowserStorage
import kotlin.io.encoding.Base64

actual fun revealFile(file: LocalFile): Unit = error("The browser can't show where ${file.name} is")

actual val canShowFiles: Boolean = false

actual fun openWithSystem(file: LocalFile) = Unit

actual object FileDialogs {
    actual suspend fun openFiles(title: String, directory: LocalFile?, filters: List<FileTypeFilter>, multiple: Boolean): List<LocalFile> {
        val accept = filters.flatMap { it.extensions }.distinct().joinToString(",") { ".$it" }
        // Saving a picked file again downloads it under its name: the browser can't write over the user's own file.
        return BrowserFiles.pick(accept, multiple).map { picked ->
            LocalFile(picked.name, picked.bytes, save = { bytes -> BrowserFiles.download(picked.name, bytes) })
        }
    }

    actual suspend fun saveFile(title: String, directory: LocalFile?, fileName: String?, filter: FileTypeFilter?): LocalFile? {
        val name = fileName ?: "untitled.${filter?.extensions?.firstOrNull() ?: "bin"}"
        return LocalFile(name, save = { bytes -> BrowserFiles.download(name, bytes) })
    }

    actual suspend fun pickFolder(title: String, directory: LocalFile?, okLabel: String?): LocalFile? = null
}

actual fun propertiesFile(file: LocalFile, comment: String): PrefsStore = platformPrefs(file.name)

actual fun platformPrefs(name: String): PrefsStore = object : PrefsStore {
    override fun get(key: String): String? = BrowserStorage["$name.$key"]

    override fun set(key: String, value: String?) {
        BrowserStorage["$name.$key"] = value
    }
}

actual fun keepPictures(cardFile: LocalFile, pictures: Map<String, ByteArray>, wholePath: (LocalFile) -> String): Map<String, String> =
    pictures.mapValues { (name, bytes) -> "data:${BrowserFiles.mimeTypeOf(name)};base64,${Base64.encode(bytes)}" }
