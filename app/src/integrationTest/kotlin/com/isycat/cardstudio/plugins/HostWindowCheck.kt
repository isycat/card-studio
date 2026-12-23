package com.isycat.cardstudio.plugins

import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.host.StudioServices
import com.isycat.cardstudio.io.FileTypes
import com.isycat.cardstudio.runStudio
import com.isycat.cardstudio.ui.IconMatch
import com.isycat.compose.ui.FileOpeners
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import toolkit.files.Product
import java.awt.Frame
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.swing.SwingUtilities
import kotlin.system.exitProcess

/**
 * The real window on the editor host, to look at under Xvfb in the cloud (`gradlew :app:hostWindowCheck --args=<files>`):
 * the card makers in build/launch4j/plugins, the files given opened as tabs, and the offer to open cardSTUDIO's files shown
 * as Windows shows it the first time. After [SHOWN_MILLIS] it writes build/host-window-check/report.txt (the window's
 * title, its icons' sizes and how alike the largest is to cardSTUDIO's icon) and quits. Settings go to a folder of its own.
 */
fun main(args: Array<String>) {
    Product.start("cardstudio", "isycat")
    val dir = Files.createTempDirectory("host-window-check").toFile()
    val installed = File("build/launch4j/plugins").listFiles { f -> f.extension == "csplugin" }.orEmpty()
    installed.forEach { it.copyTo(File(dir, "plugins/${it.name}")) }
    val plugins = PluginManager(File(dir, "plugins"))
    val failed = plugins.loadAll()
    val prefs = PreferencesConfig(File(dir, "preferences.properties"))
    val offer = FileTypes.offer(plugins, NotYetOpened)
    val services = StudioServices(prefs, plugins, CoroutineScope(SupervisorJob() + Dispatchers.Main), offer)
    Thread {
        Thread.sleep(SHOWN_MILLIS)
        SwingUtilities.invokeAndWait { report(failed) }
        exitProcess(0)
    }.apply { isDaemon = true }.start()
    runStudio(services, args)
}

private const val SHOWN_MILLIS = 20_000L

// Windows as it is before cardSTUDIO was ever asked: it opens none of the files.
private object NotYetOpened : FileOpeners {
    override fun opensThem(extensions: List<String>) = false

    override fun takeThem(extensions: List<String>) = Unit
}

private fun report(failed: List<String>) {
    val lines = Frame.getFrames().filter { it.isVisible }.map { frame ->
        val icons = frame.iconImages.map { it as? BufferedImage }
        val sizes = icons.joinToString { if (it == null) "?" else "${it.width}x${it.height}" }
        // The largest icon's shape against cardSTUDIO's icon (app-icon-128.png): 1 is the same.
        val similarity = icons.filterNotNull().maxByOrNull { it.width }?.let { IconMatch.similarity(it, IconMatch.cardStudio) }
        "window \"${frame.title}\": icons [$sizes], like cardSTUDIO's icon: ${similarity?.let { "%.3f".format(it) }}"
    }
    File("build/host-window-check").mkdirs()
    File("build/host-window-check/report.txt").writeText((lines + "plugins failed: $failed").joinToString("\n", postfix = "\n"))
}
