package com.isycat.cardstudio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import com.isycat.cardstudio.config.ConfigUtils
import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.host.PluginDocument
import com.isycat.cardstudio.host.PluginsModule
import com.isycat.cardstudio.host.SheetModule
import com.isycat.cardstudio.host.StudioColors
import com.isycat.cardstudio.host.StudioIcon
import com.isycat.cardstudio.host.StudioServices
import com.isycat.cardstudio.plugin.PluginApi
import com.isycat.cardstudio.plugins.PluginManager
import com.isycat.cardstudio.shell.NewTabScreen
import com.isycat.cardstudio.shell.NewTabTool
import com.isycat.cardstudio.startup.Startup
import com.isycat.cardstudio.ui.CardStudioTheme
import com.isycat.cardstudio.ui.CrashGuard
import com.isycat.compose.ui.FileTypesBar
import com.isycat.compose.ui.FileTypesOffer
import com.isycat.compose.ui.WindowsAppId
import com.isycat.editormodule.Command
import com.isycat.editormodule.frame.runEditor
import com.isycat.editormodule.host.EditorProgram
import com.isycat.editormodule.host.HostDocuments
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import toolkit.appshell.keys.KeyChord
import toolkit.appshell.keys.KeyCodes
import toolkit.files.Product
import toolkit.ui.MenuItem
import java.io.File

/** What this start runs from: the exe (Launch4j names it), or else the jar or classes folder. */
private fun runningFrom(): String = System.getProperty("launch4j.exefile")?.takeIf { it.isNotBlank() }
    ?: runCatching { File(PluginManager::class.java.protectionDomain.codeSource.location.toURI()).absolutePath }.getOrDefault("?")

// How far along the splash's bar is at each step before the window opens.
private const val STEP_SETTINGS = 0.2f
private const val STEP_PLUGINS = 0.5f
private const val STEP_WINDOW = 0.9f

/**
 * Lets Skia keep 1 GB of pictures on the GPU, unless `skiko.gpu.resourceCacheLimit` is set already. A card editor draws
 * full-size pictures and frame layers, 45 to 50 MB each on the GPU; with Skia's default of 256 MB a full-art card's
 * didn't fit, so every repaint uploaded them again (isycat's Espurr, 20 to 28 fps). Called before any window is made,
 * which reads it.
 */
internal fun useLargeGpuCache() {
    if (System.getProperty(GPU_CACHE_PROPERTY) == null) System.setProperty(GPU_CACHE_PROPERTY, GPU_CACHE_SIZE)
}

private const val GPU_CACHE_PROPERTY = "skiko.gpu.resourceCacheLimit"
private const val GPU_CACHE_SIZE = "1G"

/** cardSTUDIO's Windows taskbar ID (see WindowsAppId); an installer's shortcuts must carry the same one. */
internal const val APP_USER_MODEL_ID = "Isycat.CardStudio"

/** The program's name, as its window and messages say it. */
internal const val APP_NAME = "cardSTUDIO"

/**
 * Starts cardSTUDIO on the editor host: the window, tabs, saving, undo, keys and Preferences are the host's, and the print
 * sheet and the card generators of the plugins are its modules. Plugins load before the window opens, as the host's
 * modules install before any document does; plugin files given on the command line are installed first.
 */
fun main(args: Array<String>) {
    // Before any window: the exe runs the app in javaw.exe, so without this the window doesn't group with the exe's pin.
    WindowsAppId.setForProcess(APP_USER_MODEL_ID)
    useLargeGpuCache()
    CrashGuard.install()
    Product.start("cardstudio", "isycat")
    val startup = Startup { ConfigUtils.getConfigFile("startup.log") }
    startup.record("Running ${runningFrom()}")
    startup.step("Reading your settings…", STEP_SETTINGS)
    val prefs = PreferencesConfig()
    val plugins = PluginManager(PluginManager.defaultDir(), prefs.disabledPlugins) { prefs.disabledPlugins = it }
    val (pluginFiles, files) = args.partition { !it.startsWith("--") && File(it).extension.lowercase() in PluginApi.EXTENSIONS }
    startup.step("Loading plugins…", STEP_PLUGINS)
    startup.record("Plugins folder ${plugins.dir.absolutePath}")
    pluginFiles.forEach { file -> plugins.install(File(file)).onFailure { startup.record("Couldn't install $file: ${it.message}") } }
    val failed =
        runBlocking {
            plugins.loadAllInBackground(
                onLoading = { startup.record("Loading plugin ${it.name}") },
                onSkipped = { startup.record("Skipped plugin ${it.name}: switched off in Settings") },
                onFailed = { file, cause ->
                    startup.record("Couldn't load plugin ${file.name}: ${cause.javaClass.name}: ${cause.message}")
                },
            )
        }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val services = StudioServices(prefs, plugins, scope)
    if (failed.isNotEmpty()) services.statusLine.show("Couldn't load ${failed.size} plugin(s): ${failed.joinToString("; ")}")
    startup.step("Opening the window…", STEP_WINDOW)
    startup.finish("Window opening")
    runStudio(services, files.toTypedArray())
}

/**
 * Opens cardSTUDIO's window on the editor host with [services] (the plugins already loaded) and opens [files] in it.
 * Returns when the app quits.
 */
internal fun runStudio(services: StudioServices, files: Array<String>) {
    runEditor(studioProgram(services), files, modules = studioModules(services))
}

/** cardSTUDIO as a program of the editor host: its name, icon, colours, file offer bar, start screen and tab icons. */
internal fun studioProgram(services: StudioServices): EditorProgram = EditorProgram(
    id = "cardstudio",
    name = APP_NAME,
    colors = StudioColors,
    // cardSTUDIO's own icon: the frame draws it in the title bar and on every window and dialog (the taskbar).
    icon = StudioIcon,
    // The offer to open cardSTUDIO's files on a double-click, under the window's bar whatever is in front.
    body = { content -> WithFileTypesOffer(services.fileTypes, content) },
    start = { documents -> StartScreen(services, documents) },
    // Load plugin…, in the menu after New as before the host (Preferences > Plugins has it too).
    menu = {
        listOf(MenuItem("Load plugin…", icon = Icons.Outlined.Extension) { services.scope.launch { services.settings.loadPlugin() } })
    },
    // Ctrl+T opens the new tab, as it did before the host; Ctrl+N stays the host's New, which shows it too.
    standardKeys = mapOf(Command.NEW.id to listOf(KeyChord(KeyCodes.N, control = true), KeyChord(KeyCodes.T, control = true))),
    // A card maker's tab shows its plugin's icon, a sheet's the program's.
    documentIcon = { document ->
        if (document is PluginDocument) document.app.tabIcon ?: Icons.Outlined.Extension else Icons.Default.GridView
    },
)

/** The modules cardSTUDIO runs on the host: the print sheet and the plugins' card makers. */
internal fun studioModules(services: StudioServices) = listOf(SheetModule(services), PluginsModule(services))

/** [content] with the offer to open cardSTUDIO's files on a double-click above it, while there is one. */
@Composable
private fun WithFileTypesOffer(offer: FileTypesOffer, content: @Composable () -> Unit) {
    LaunchedEffect(offer, offer.offering) { offer.look() }
    Column(Modifier.fillMaxSize()) {
        CardStudioTheme { FileTypesBar(offer) }
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}

/**
 * What shows with no document open (the new tab): a large outlined button for each kind of document, with the icon its
 * tabs show, centred in the window, and Open project.
 */
@Composable
private fun StartScreen(services: StudioServices, documents: HostDocuments) {
    val tools = documents.extensions.files.map { type ->
        val app = services.plugins.microApps.firstOrNull { PluginsModule.typeId(it) == type.id }
        NewTabTool(
            id = type.id,
            title = app?.title ?: SHEET_TITLE,
            icon = { if (app != null) app.Icon() else androidx.compose.material3.Icon(type.icon, null) },
            onPick = { if (!documents.new(type)) services.statusLine.show("${type.name} could not start a new document") },
        )
    }
    CardStudioTheme { NewTabScreen(tools, onOpen = documents::chooseFile) }
}

/** The print sheet's name on the new tab and its tabs, as before the host. */
private const val SHEET_TITLE = "Print sheet"
