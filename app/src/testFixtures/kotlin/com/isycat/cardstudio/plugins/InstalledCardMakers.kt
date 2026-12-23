package com.isycat.cardstudio.plugins

import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.host.StudioServices
import com.isycat.cardstudio.plugin.MicroApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.nio.file.Files

/**
 * The card makers installed beside the exe (app/build/launch4j/plugins), for tests that drive the whole window with
 * them. They're loaded from copies in a folder of the test's own ([dir]), as the app loads them, so the installed files
 * are only read. [available] is false when they aren't all installed; such tests are skipped.
 */
class InstalledCardMakers(val games: List<String> = listOf("mtg", "ptcg", "riftbound")) {
    private val installed = File("build/launch4j/plugins")

    val available: Boolean get() = games.all { File(installed, "$it.csplugin").isFile }

    /** Where the test keeps its copies, the app's preferences and any files it makes. */
    val dir: File = Files.createTempDirectory("installed").toFile()

    val plugins: PluginManager by lazy {
        games.forEach { File(installed, "$it.csplugin").copyTo(File(dir, "plugins/$it.csplugin")) }
        PluginManager(File(dir, "plugins"))
    }

    /** The app's services over [plugins], with no file dialogs. */
    fun services(): StudioServices =
        StudioServices(PreferencesConfig(File(dir, "p.properties")), plugins, CoroutineScope(Dispatchers.Unconfined))

    /** The tool of the card maker in `<file>.csplugin`. */
    fun tool(file: String): MicroApp = plugins.loaded.single { it.file.nameWithoutExtension == file }.plugin.microApps.single()

    /** The location of the installed card makers, for a skipped test's message. */
    val installedPath: String get() = installed.absolutePath
}
