package com.isycat.cardstudio.io

import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.core.CardFile
import com.isycat.cardstudio.core.ImageLoader
import com.isycat.cardstudio.core.ProjectFile
import com.isycat.cardstudio.plugin.MicroAppFileType
import com.isycat.cardstudio.plugin.PluginApi
import com.isycat.compose.ui.FileTypeFilter
import com.isycat.compose.ui.NativeFileDialogs
import java.awt.Window
import java.io.File

/** The platform's own open, save and folder dialogs, starting in the folders used last time, and the recent projects. */
class Dialogs(private val prefs: PreferencesConfig, private val owner: () -> Window?) {
    val recentProjects: List<File> get() = prefs.recentProjects

    fun rememberProject(file: File) = prefs.rememberProject(file)

    /**
     * Asks for card images, or `.cscard` cards (older `.chcard` ones too), or the plugins' card files ([cardFileTypes]),
     * to add.
     */
    suspend fun pickImages(title: String = "Add card images", cardFileTypes: List<MicroAppFileType> = emptyList()): List<File> {
        val files = NativeFileDialogs.openFiles(owner(), title, prefs.imageDir, pickerFilters(cardFileTypes), multiple = true)
        files.firstOrNull()?.parentFile?.let { prefs.imageDir = it }
        return files
    }

    /** Asks where to export one card, suggesting [name]; the .cscard extension is added when left off. */
    suspend fun pickCardToSave(name: String): File? =
        NativeFileDialogs.saveFile(owner(), "Export card", prefs.cardDir ?: prefs.imageDir, "$name.${CardFile.EXTENSION}", CARDS_TO_SAVE)
            ?.also { prefs.cardDir = it.parentFile }

    /** Asks for a folder to export several cards into, one file each. */
    suspend fun pickCardsDir(count: Int): File? =
        NativeFileDialogs.pickFolder(owner(), "Export $count cards to folder", prefs.cardDir ?: prefs.imageDir, okLabel = "Export here")
            ?.also { prefs.cardDir = it }

    suspend fun pickExportDir(): File? =
        NativeFileDialogs.pickFolder(owner(), "Export layers to folder", prefs.exportDir, okLabel = "Export here")
            ?.also { prefs.exportDir = it }

    /**
     * Asks where to save an export as one file, suggesting [fileName] in the folder exports last went to; the
     * [extension] (of the file type [typeName]) is added when left off.
     */
    suspend fun pickExportFile(title: String, fileName: String, typeName: String, extension: String): File? =
        NativeFileDialogs.saveFile(owner(), title, prefs.exportDir, fileName, FileTypeFilter(typeName, extension))
            ?.also { prefs.exportDir = it.parentFile }

    /** Asks for a `.cshproj` project to open, or an older `.chproj` one. */
    suspend fun pickProjectToOpen(): File? = NativeFileDialogs.openFiles(owner(), "Open project", prefs.projectDir, listOf(PROJECTS))
        .firstOrNull()
        ?.also { prefs.projectDir = it.parentFile }

    /**
     * Asks where to save the project, starting from [current] (as a .cshproj, when it's an older .chproj); the .cshproj
     * extension is added when left off.
     */
    suspend fun pickProjectToSave(current: File?): File? {
        val directory = current?.parentFile ?: prefs.projectDir
        val name = current?.let(ProjectIo::saveName) ?: "Untitled.${ProjectFile.EXTENSION}"
        val file = NativeFileDialogs.saveFile(owner(), "Save project as", directory, name, PROJECTS_TO_SAVE) ?: return null
        prefs.projectDir = file.parentFile
        return file
    }

    suspend fun pickPlugin(): File? = NativeFileDialogs.openFiles(owner(), "Load plugin", null, listOf(PLUGINS)).firstOrNull()

    private companion object {
        val IMAGES = FileTypeFilter("Card images", ImageLoader.supportedExtensions.sorted())
        val CARDS = FileTypeFilter("cardSTUDIO cards", CardFile.EXTENSIONS)
        val CARDS_TO_SAVE = FileTypeFilter("cardSTUDIO cards", CardFile.EXTENSION)
        val IMAGES_AND_CARDS = FileTypeFilter("Card images and cards", IMAGES.extensions + CARDS.extensions)

        /** What the image picker offers: images and cards of every kind together, then each kind, the plugins' by name. */
        fun pickerFilters(cardFileTypes: List<MicroAppFileType>): List<FileTypeFilter> {
            val plugins = cardFileTypes.groupBy {
                it.description
            }.map { (name, types) -> FileTypeFilter("$name files", types.map { it.extension }) }
            val all = FileTypeFilter(IMAGES_AND_CARDS.name, IMAGES_AND_CARDS.extensions + plugins.flatMap { it.extensions })
            return listOf(all, IMAGES, CARDS) + plugins
        }
        val PROJECTS = FileTypeFilter("cardSTUDIO projects", ProjectFile.EXTENSIONS)
        val PROJECTS_TO_SAVE = FileTypeFilter("cardSTUDIO projects", ProjectFile.EXTENSION)
        val PLUGINS = FileTypeFilter("cardSTUDIO plugins", PluginApi.EXTENSIONS)
    }
}
