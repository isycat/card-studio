package com.isycat.cardstudio.kit.platform

import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.cardstudio.layered.LayeredFiles
import com.isycat.compose.ui.FileTypeFilter
import com.isycat.compose.ui.NativeFileDialogs
import java.awt.Desktop
import java.awt.KeyboardFocusManager
import java.awt.Window
import java.io.File
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

actual fun revealFile(file: LocalFile) = LayeredFiles.reveal(file)

actual val canShowFiles: Boolean = true

actual fun openWithSystem(file: LocalFile) = Desktop.getDesktop().open(file)

actual object FileDialogs {
    actual suspend fun openFiles(title: String, directory: LocalFile?, filters: List<FileTypeFilter>, multiple: Boolean): List<LocalFile> =
        NativeFileDialogs.openFiles(owner(), title, directory, filters, multiple)

    actual suspend fun saveFile(title: String, directory: LocalFile?, fileName: String?, filter: FileTypeFilter?): LocalFile? =
        NativeFileDialogs.saveFile(owner(), title, directory, fileName, filter)

    actual suspend fun pickFolder(title: String, directory: LocalFile?, okLabel: String?): LocalFile? =
        NativeFileDialogs.pickFolder(owner(), title, directory, okLabel)

    /** The window dialogs belong to: whichever of the app's windows is active. */
    fun owner(): Window? = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
        ?: Window.getWindows().firstOrNull { it.isShowing }
}

actual fun propertiesFile(file: LocalFile, comment: String): PrefsStore = PropertiesFile(file, comment)

/** Settings in a properties file: read once, written whenever one changes. */
private class PropertiesFile(private val file: File, private val comment: String) : PrefsStore {
    private val props = Properties().apply { if (file.exists()) runCatching { file.inputStream().use { load(it) } } }

    override fun get(key: String): String? = props.getProperty(key)

    override fun set(key: String, value: String?) {
        if (value == null) props.remove(key) else props.setProperty(key, value)
        runCatching {
            file.parentFile?.mkdirs()
            file.outputStream().use { props.store(it, comment) }
        }
    }
}

actual fun platformPrefs(name: String): PrefsStore = object : PrefsStore {
    private val values = ConcurrentHashMap<String, String>()

    override fun get(key: String): String? = values[key]

    override fun set(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
    }
}

actual fun keepPictures(cardFile: LocalFile, pictures: Map<String, ByteArray>, wholePath: (LocalFile) -> String): Map<String, String> {
    val dir = File(cardFile.parentFile, "${cardFile.nameWithoutExtension}-art").apply { mkdirs() }
    return pictures.mapValues { (name, bytes) ->
        val target = File(dir, name)
        target.writeBytes(bytes)
        wholePath(target)
    }
}
