package com.isycat.cardstudio.io

import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.core.CardFile
import com.isycat.cardstudio.core.ProjectFile
import com.isycat.cardstudio.plugin.MicroAppFileType
import com.isycat.cardstudio.plugin.PluginApi
import com.isycat.cardstudio.plugins.PluginManager
import com.isycat.cardstudio.shell.APP_NAME
import com.isycat.compose.ui.FileOpeners
import com.isycat.compose.ui.FileTypesOffer
import com.isycat.compose.ui.WindowsFileAssociation
import com.isycat.compose.ui.WindowsFileOpeners
import java.io.File

/** cardSTUDIO's own file types, and where it runs from, for Windows to open them in it. */
object FileTypes {
    /**
     * The installed executable: Launch4j's exe and jpackage's launcher each say where they are. Null when running from
     * Gradle or a plain jar, where there's no exe to point Windows at.
     */
    val executable: File?
        get() = (System.getProperty("launch4j.exefile") ?: System.getProperty("jpackage.app-path"))?.let(::File)?.takeIf { it.isFile }

    /** The sheet's files: projects (`.cshproj`, older `.chproj`) and cards (`.cscard`, older `.chcard`). */
    val sheet: List<FileType> =
        ProjectFile.EXTENSIONS.map { FileType(it, "cardSTUDIO project", "Isycat.CardStudio.Project") } +
            CardFile.EXTENSIONS.map { FileType(it, "cardSTUDIO card", "Isycat.CardStudio.Card") }

    /** Plugins (`.csplugin`, older `.chplugin`): opening one installs it. */
    val plugins: List<FileType> = PluginApi.EXTENSIONS.map { FileType(it, "cardSTUDIO plugin", "Isycat.CardStudio.Plugin") }

    /** The older extensions (`.chproj`, `.chcard`, `.chplugin`): still opened, but not named when asking. */
    val older: Set<String> = setOf(ProjectFile.OLD_EXTENSION, CardFile.OLD_EXTENSION, PluginApi.OLD_EXTENSION)

    /** A plugin tab's own files, each a type of its own named as the tab names it. */
    fun of(types: List<MicroAppFileType>): List<FileType> =
        types.map { FileType(it.extension, it.description, "Isycat.CardStudio.${it.extension.lowercase()}") }

    /** Every file cardSTUDIO opens: the sheet's, plugins, and each plugin tab's own ([tabs]). Each extension once. */
    fun all(tabs: List<MicroAppFileType>): List<FileType> = (sheet + plugins + of(tabs)).distinctBy { it.extension.lowercase() }

    /** What Windows is told about [types] opened by [exe]. */
    fun associations(types: List<FileType>, exe: File): List<WindowsFileAssociation.Association> =
        types.map { WindowsFileAssociation.Association(it.extension, it.progId, it.description, exe) }

    /**
     * The registry for the running exe, for the offer to open [types] ([com.isycat.compose.ui.FileTypesOffer]); null
     * off Windows or without an exe, where nothing is asked.
     */
    fun windows(types: () -> List<FileType>): FileOpeners? = WindowsFileOpeners.here { extension, exe ->
        val type =
            types().firstOrNull { it.extension.equals(extension, ignoreCase = true) }
                ?: FileType(extension, "cardSTUDIO file", "Isycat.CardStudio.${extension.lowercase()}")
        associations(listOf(type), exe).single()
    }

    /** Every file cardSTUDIO opens now, the tabs of the plugins [plugins] has loaded included. */
    fun all(plugins: PluginManager): List<FileType> =
        all(plugins.microApps.flatMap { tab -> runCatching { tab.fileTypes }.getOrDefault(emptyList()) })

    /**
     * The offer, under the title bar whatever tab is in front, to open every cardSTUDIO file on a double-click, as
     * moonshine and dittoCAD make it: Windows is asked through [openers] (null: nothing is asked), and whether to offer
     * is [offering], [keepOffering] hearing every change.
     */
    fun offer(
        plugins: PluginManager,
        openers: FileOpeners?,
        offering: Boolean = true,
        keepOffering: (Boolean) -> Unit = {},
    ): FileTypesOffer = FileTypesOffer(APP_NAME, { all(plugins).map { it.extension } }, openers, offering, keepOffering, unnamed = older)

    /** [offer] on Windows, for the running exe, kept in [prefs]: what the app makes as it starts. */
    fun offer(plugins: PluginManager, prefs: PreferencesConfig): FileTypesOffer =
        offer(plugins, windows { all(plugins) }, prefs.offerFileTypes) { prefs.offerFileTypes = it }
}

/** One of the file types cardSTUDIO opens: files ending `.[extension]`, a [description], kept in the registry as [progId]. */
data class FileType(val extension: String, val description: String, val progId: String)
