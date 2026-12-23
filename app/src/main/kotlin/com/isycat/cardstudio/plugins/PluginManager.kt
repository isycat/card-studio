package com.isycat.cardstudio.plugins

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.isycat.cardstudio.plugin.Exporter
import com.isycat.cardstudio.plugin.MicroApp
import com.isycat.cardstudio.plugin.Plugin
import com.isycat.cardstudio.plugin.PluginApi
import com.isycat.cardstudio.ui.PngExport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLClassLoader
import java.util.ServiceLoader

/** A plugin that's been loaded: its file in the plugins folder, and the plugin itself. */
class LoadedPlugin(val file: File, val plugin: Plugin, internal val loader: URLClassLoader) {
    /** How Settings names it: its name and version. */
    val label: String get() = "${plugin.name} ${plugin.version}"

    /** The plugin's exporters, read once. */
    internal val exporters: List<Exporter> by lazy { exportersOf(plugin) }
}

/** An exporter a plugin adds, and the plugin. */
class PluginExporter(val exporter: Exporter, val plugin: LoadedPlugin)

/** [plugin]'s exporters, or none if asking for them fails (a plugin built for an older app that broke on it). */
internal fun exportersOf(plugin: Plugin): List<Exporter> = runCatching { plugin.exporters }.getOrElse { emptyList() }

/**
 * One plugin file in the plugins folder, as Settings lists it: [loaded] while it's switched on and loads, with the
 * reason it wouldn't load in [error] otherwise. A switched-off one keeps the [label] it last loaded with.
 */
class PluginEntry(val file: File, val enabled: Boolean, val loaded: LoadedPlugin?, val error: String?, val label: String)

/** Where loading the plugins has got: [file] is being loaded, the [done] before it are, out of [count]. */
data class PluginLoading(val file: File, val done: Int, val count: Int) {
    /** The plugin's name as the user knows it before it's loaded: its file's name, e.g. "ptcg". */
    val name: String get() = file.nameWithoutExtension

    /** How far along, from 0 to 1, counting this one as half done. */
    val fraction: Float get() = if (count == 0) 1f else (done + HALF) / count

    private companion object {
        const val HALF = 0.5f
    }
}

/**
 * cardSTUDIO's plugins: the `.csplugin` jars in [dir], the plugins folder beside the exe, and older `.chplugin` ones,
 * unless the same plugin (by name) is there as a `.csplugin` too, which is then the one used. Each is loaded in a class
 * loader of its own on top of the app's, so it shares the app's Compose and plugin API but not other plugins' classes.
 * Loading one from elsewhere copies it into [dir] first, so it's there again next time. A plugin can be switched off
 * without removing it: it stays in [dir] but isn't loaded. [disabled] starts as the ones switched off last time, by
 * file name with the label each last loaded with, and [onDisabledChange] is told whenever that changes.
 */
class PluginManager(
    val dir: File,
    disabled: Map<String, String> = emptyMap(),
    /** Plugins that come with the app rather than from [dir]: their tabs come first, and they can't be switched off. */
    private val bundled: List<Plugin> = emptyList(),
    /**
     * Where this run keeps the copies the plugins are loaded from ([LoadedCopies]), so a plugin file replaced in [dir]
     * while the app runs can't break the plugin.
     */
    private val copies: LoadedCopies = LoadedCopies.forThisRun(),
    private val onDisabledChange: (Map<String, String>) -> Unit = {},
) {
    var loaded by mutableStateOf(listOf<LoadedPlugin>())
        private set

    /** The switched-off plugins' file names, each with the label it last loaded with. */
    var disabled by mutableStateOf(disabled)
        private set

    private var files by mutableStateOf(listOf<File>())
    private var errors by mutableStateOf(mapOf<String, String>())

    /** While [loadAllInBackground] runs: the plugin file it's loading, how many it has done and how many there are. */
    var loading by mutableStateOf<PluginLoading?>(null)
        private set

    /** The microapps the bundled plugins add, then the loaded ones', in the order of their files' names. */
    val microApps: List<MicroApp> get() = bundled.flatMap { it.microApps } +
        loaded.sortedBy { it.file.name.lowercase() }.flatMap { it.plugin.microApps }

    /**
     * The exporters the loaded plugins add, in the order of their files' names, each with the plugin it's from. One
     * that fails to give its exporters gives none.
     */
    val exporters: List<PluginExporter>
        get() = loaded.sortedBy { it.file.name.lowercase() }.flatMap { plugin -> plugin.exporters.map { PluginExporter(it, plugin) } }

    /** Every plugin in [dir], on or off, in name order. */
    val entries: List<PluginEntry>
        get() = files.map { file ->
            val plugin = loaded.firstOrNull { it.file.name == file.name }
            val enabled = file.name !in disabled
            PluginEntry(file, enabled, plugin, errors[file.name], plugin?.label ?: disabled[file.name] ?: file.nameWithoutExtension)
        }

    /** Loads every plugin in [dir] that isn't switched off, in name order. Returns what couldn't be loaded, one line each. */
    fun loadAll(): List<String> {
        refreshFiles()
        return files.filter {
            it.name !in disabled
        }.mapNotNull { file -> load(file).exceptionOrNull()?.let { "${file.name}: ${it.message}" } }
    }

    /**
     * Loads the same plugins as [loadAll], each one's classes and construction on a background thread so the window
     * stays responsive, and each added (its tabs and exporters joining) back on the caller's thread as soon as it's
     * ready. [loading] says which it's on meanwhile, and [onLoading] hears it too. [onSkipped] hears each file left out
     * as switched off, and [onFailed] each that failed, with why. Returns what couldn't be loaded.
     */
    suspend fun loadAllInBackground(
        onLoading: (PluginLoading) -> Unit = {},
        onSkipped: (File) -> Unit = {},
        onFailed: (File, Throwable) -> Unit = { _, _ -> },
    ): List<String> {
        refreshFiles()
        val (wanted, off) = files.partition { it.name !in disabled }
        off.forEach(onSkipped)
        val failed = mutableListOf<String>()
        try {
            wanted.forEachIndexed { index, file ->
                val step = PluginLoading(file, index, wanted.size)
                loading = step
                onLoading(step)
                val made = withContext(Dispatchers.IO) { instantiate(file) }
                made.mapCatching { (plugin, loader) -> register(file, plugin, loader) }
                    .exceptionOrNull()
                    ?.let {
                        failed += "${file.name}: ${it.message}"
                        onFailed(file, it)
                    }
            }
        } finally {
            loading = null
        }
        return failed
    }

    /** Copies [file] into [dir], replacing nothing that's loaded, and loads it. */
    fun install(file: File): Result<LoadedPlugin> = runCatching {
        require(isPlugin(file)) { "${file.name} isn't a .${PluginApi.EXTENSION} plugin" }
        val target = File(dir, file.name)
        // The same plugin by either name, its .csplugin or an older .chplugin.
        loaded.firstOrNull { samePlugin(it.file, target) }?.let { same ->
            error("${same.file.name} is already loaded; remove it first to replace it")
        }
        val current = File(dir, "${target.nameWithoutExtension}.${PluginApi.EXTENSION}")
        check(target.extension.equals(PluginApi.EXTENSION, ignoreCase = true) || !current.isFile) {
            "${current.name} is in the plugins folder already, and is the one used"
        }
        val copied = file.canonicalFile != target.canonicalFile
        if (copied) {
            dir.mkdirs()
            file.copyTo(target, overwrite = true)
        }
        // A plugin loaded by hand is wanted on, even if a file of that name was switched off before.
        setDisabled(target.name, null)
        load(target).onFailure { if (copied) target.delete() }.also { refreshFiles() }.getOrThrow()
    }

    /** Switches the plugin in [file] on, loading it and adding its tabs, or off, unloading it but keeping the file. */
    fun setEnabled(file: File, enabled: Boolean): Result<Unit> = runCatching {
        if (enabled) {
            setDisabled(file.name, null)
            if (loaded.none { it.file.name == file.name }) load(file).getOrThrow()
        } else {
            val plugin = loaded.firstOrNull { it.file.name == file.name }
            setDisabled(file.name, plugin?.label ?: disabled[file.name] ?: file.nameWithoutExtension)
            errors = errors - file.name
            plugin?.let(::unload)
        }
    }

    /** Unloads the plugin in [file] if it's loaded, taking its tabs away, and deletes the file from [dir]. */
    fun remove(file: File): Result<Unit> = runCatching {
        loaded.firstOrNull { it.file.name == file.name }?.let(::unload)
        setDisabled(file.name, null)
        errors = errors - file.name
        check(!file.exists() || file.delete()) { "${file.name} is unloaded, but couldn't be deleted from ${dir.path}" }
        refreshFiles()
    }

    private fun unload(plugin: LoadedPlugin) {
        loaded = loaded - plugin
        plugin.loader.close()
    }

    private fun setDisabled(name: String, label: String?) {
        val changed = if (label == null) disabled - name else disabled + (name to label)
        if (changed != disabled) {
            disabled = changed
            onDisabledChange(changed)
        }
    }

    private fun refreshFiles() {
        val found = dir.listFiles { file -> file.isFile && isPlugin(file) }.orEmpty()
        // A plugin that's there as both a .csplugin and an older .chplugin is its .csplugin: the other isn't loaded or listed.
        files = found
            .groupBy { it.nameWithoutExtension.lowercase() }
            .values
            .flatMap { same -> same.filter { it.extension.equals(PluginApi.EXTENSION, ignoreCase = true) }.ifEmpty { same } }
            .sortedBy { it.name.lowercase() }
    }

    private fun isPlugin(file: File) = file.extension.lowercase() in PluginApi.EXTENSIONS

    private fun samePlugin(a: File, b: File) = a.nameWithoutExtension.equals(b.nameWithoutExtension, ignoreCase = true)

    private fun load(file: File): Result<LoadedPlugin> = instantiate(file).mapCatching { (plugin, loader) ->
        register(file, plugin, loader)
    }

    /**
     * Makes the plugin in [file], in a class loader of its own: the slow part, which touches no state here, so it can run
     * on any thread. A failure is noted against [file] and its loader closed.
     */
    private fun instantiate(file: File): Result<Pair<Plugin, URLClassLoader>> {
        val copy = runCatching { copies.copyOf(file) }.getOrElse { cause ->
            errors = errors + (file.name to "couldn't copy it to load: ${cause.message ?: cause.javaClass.simpleName}")
            return Result.failure(cause)
        }
        val loader = URLClassLoader(arrayOf(copy.toURI().toURL()), Plugin::class.java.classLoader)
        return runCatching {
            // Only the plugin's own entry counts, not ones its parent (the app) could see.
            val found = ServiceLoader.load(Plugin::class.java, loader).stream().filter { it.type().classLoader === loader }.toList()
            val plugin =
                found.singleOrNull()?.get()
                    ?: error(if (found.isEmpty()) "it doesn't name a ${Plugin::class.java.name}" else "it names more than one plugin")
            check(plugin.apiVersion <= PluginApi.VERSION) { "it needs a newer cardSTUDIO (plugin API ${plugin.apiVersion})" }
            plugin to loader
        }.onFailure { failed(file, loader, it) }
    }

    /** Adds [plugin], made from [file] by [instantiate], unless its tabs or exporters clash with ones already there. */
    private fun register(file: File, plugin: Plugin, loader: URLClassLoader): LoadedPlugin = runCatching {
        val taken = (BUILT_IN + microApps.map { it.id }).toSet()
        plugin.microApps.firstOrNull { it.id in taken }?.let { error("another tab already has the id ${it.id}") }
        val exporterIds = (BUILT_IN_EXPORTERS + exporters.map { it.exporter.id }).toSet()
        exportersOf(plugin).firstOrNull { it.id in exporterIds }?.let { error("another export already has the id ${it.id}") }
        LoadedPlugin(file, plugin, loader).also {
            loaded = loaded + it
            errors = errors - file.name
        }
    }.onFailure { failed(file, loader, it) }.getOrThrow()

    private fun failed(file: File, loader: URLClassLoader, cause: Throwable) {
        loader.close()
        errors = errors + (file.name to (cause.message ?: cause.javaClass.simpleName))
    }

    companion object {
        /** The built-in microapps' ids, which no plugin's may take. */
        val BUILT_IN = setOf("sheet", "settings")

        /** The app's own exporters' ids, which no plugin's may take. */
        val BUILT_IN_EXPORTERS = setOf(PngExport.ID)

        private const val DIR_PROPERTY = "cardstudio.pluginsDir"
        private const val DIR_NAME = "plugins"

        /**
         * The plugins folder: beside the exe (Launch4j names it), or beside the jar or classes the app runs from;
         * [DIR_PROPERTY] points it elsewhere, as `gradlew :app:run` does.
         */
        fun defaultDir(): File {
            System.getProperty(DIR_PROPERTY)?.takeIf { it.isNotBlank() }?.let { return File(it) }
            System.getProperty("launch4j.exedir")?.takeIf { it.isNotBlank() }?.let { return File(it, DIR_NAME) }
            val source = runCatching { File(PluginManager::class.java.protectionDomain.codeSource.location.toURI()) }.getOrNull()
            val home = if (source?.isFile == true) source.parentFile else source
            return File(home ?: File("."), DIR_NAME)
        }
    }
}

/**
 * The copies of plugin files this run loads from, in [dir]. A plugin's classes are read from its jar as they're first
 * used, which can be long after it loads (an exporter's when it first exports); if the file in the plugins folder were
 * replaced meanwhile, as copying a new version over it does, those reads would hit the new file's bytes and fail
 * ("EOF"). Loading from a copy of its own keeps the plugin whole until the app closes.
 */
class LoadedCopies(val dir: File) {
    private var count = 0

    /** A copy of [file] to load from, made now. */
    @Synchronized
    fun copyOf(file: File): File {
        dir.mkdirs()
        val copy = File(dir, "${++count}-${file.name}")
        file.copyTo(copy, overwrite = true)
        return copy
    }

    companion object {
        private const val ROOT = "cardstudio-plugins"

        /**
         * This run's copies, in the temporary folder under its process id, after clearing away earlier runs' copies whose
         * process has ended (Windows can't delete a copy while its run has it open, so each run tidies the ones before).
         */
        fun forThisRun(root: File = File(System.getProperty("java.io.tmpdir"), ROOT)): LoadedCopies {
            val pid = ProcessHandle.current().pid()
            root.listFiles { dir: File -> dir.isDirectory }.orEmpty().forEach { run ->
                val other = run.name.toLongOrNull() ?: return@forEach
                if (other != pid && ProcessHandle.of(other).isEmpty) run.deleteRecursively()
            }
            return LoadedCopies(File(root, pid.toString()))
        }
    }
}
