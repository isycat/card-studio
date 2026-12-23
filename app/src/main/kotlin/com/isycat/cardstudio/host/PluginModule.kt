package com.isycat.cardstudio.host

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onKeyEvent
import com.isycat.cardstudio.config.ConfigUtils
import com.isycat.cardstudio.io.CardIo
import com.isycat.cardstudio.plugin.MicroApp
import com.isycat.cardstudio.plugin.MicroAppDocument
import com.isycat.cardstudio.plugin.MicroAppFileType
import com.isycat.cardstudio.plugin.MicroAppHost
import com.isycat.cardstudio.plugin.PluginCard
import com.isycat.cardstudio.ui.CardStudioTheme
import com.isycat.cardstudio.ui.SettingsScreen
import com.isycat.cardstudio.ui.StatusBar
import com.isycat.cardstudio.ui.toCard
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.extension.EditorExtension
import com.isycat.editormodule.extension.EditorExtensionHost
import com.isycat.editormodule.extension.EditorModuleApi
import com.isycat.editormodule.extension.FileDocumentType
import com.isycat.editormodule.extension.PanelPlace
import com.isycat.editormodule.extension.SaveOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import toolkit.appshell.PreferencesPage
import toolkit.files.FilePath
import toolkit.ui.MenuItem
import toolkit.ui.model.Edit
import toolkit.ui.model.UndoStack
import java.io.File

/**
 * The card generators the plugins bring: each plugin's [MicroApp] is a kind of file, and each of its documents a tab.
 * The module knows plugins only through the plugin API, never what a plugin makes.
 */
class PluginsModule(private val services: StudioServices) : EditorExtension {
    override val id = "cardstudio.plugins"
    override val name = "Card generators"
    override val apiVersion = EditorModuleApi.VERSION

    override fun install(host: EditorExtensionHost) {
        host.preferences(
            PreferencesPage(
                "Plugins",
                Icons.Outlined.Extension,
                "The card generators, how exports are ranked and the offer to open cardSTUDIO's files",
            ) { modifier ->
                CardStudioTheme { Box(modifier) { SettingsScreen(services.settings) } }
            },
        )
        val apps = services.plugins.microApps
        apps.forEach { host.files(PluginType(services, it)) }
        if (apps.isNotEmpty()) host.layer { place -> PluginSync(services, apps, place) }
    }

    companion object {
        /** The id of the kind of file [app] opens, as the host's start and New list it. */
        fun typeId(app: MicroApp): String = "cardstudio.plugin.${app.id}"
    }
}

/**
 * The documents of one plugin tab as the host has them, each made once for as long as the tab has it open. A card maker
 * whose editor is not made yet has no document to show: [starting] is the tab that makes its editor, and becomes the
 * first document the editor reports.
 */
private class PluginDocuments(private val services: StudioServices) {
    private val made = HashMap<Pair<String, String>, PluginDocument>()
    private val waiting = HashMap<String, PluginDocument>()

    fun of(app: MicroApp, id: String): PluginDocument = made.getOrPut(app.id to id) {
        waiting.remove(app.id)?.also { it.bind(id) } ?: PluginDocument(services, app, id)
    }

    /** The tab that shows [app]'s editor until the editor reports its first document, which it then is. */
    fun starting(app: MicroApp): PluginDocument = waiting.getOrPut(app.id) { PluginDocument(services, app, null) }

    fun forget(app: MicroApp, id: String?) {
        if (id == null) waiting.remove(app.id) else made.remove(app.id to id)
    }

    fun known(app: MicroApp, id: String): Boolean = (app.id to id) in made
}

private val documentsOf = java.util.WeakHashMap<StudioServices, PluginDocuments>()

private fun StudioServices.pluginDocuments(): PluginDocuments = synchronized(documentsOf) {
    documentsOf.getOrPut(this) { PluginDocuments(this) }
}

/** What a plugin says, or [fallback] when it fails: a plugin's bug does not take the app down. */
private fun <T> MicroApp.safely(services: StudioServices, fallback: T, read: MicroApp.() -> T): T = runCatching { read() }.getOrElse {
    services.statusLine.show("A plugin failed: ${it.message ?: it.javaClass.simpleName}")
    fallback
}

/** The kind of file one plugin tab opens. */
private class PluginType(private val services: StudioServices, private val app: MicroApp) : FileDocumentType {
    override val id = PluginsModule.typeId(app)
    override val name = app.title
    override val icon = Icons.Outlined.Extension
    override val extensions: List<String> = app.safely(services, emptyList<MicroAppFileType>()) { fileTypes }.map { it.extension }

    private val host: MicroAppHost = services.hostFor(app)

    private fun frontOf(): PluginDocument? {
        val ids = app.safely(services, emptyList<MicroAppDocument>()) { documents }.map { it.id }
        val id = app.safely(services, null as String?) { frontDocument }?.takeIf { it in ids } ?: ids.lastOrNull() ?: return null
        return services.pluginDocuments().of(app, id)
    }

    /**
     * A new card: the editor's new blank card. A card maker makes its editor only when its screen first shows, and the
     * editor starts with a blank card; before that, the new tab is the one that shows the screen and so makes it.
     */
    override fun new(context: DocumentContext): EditorDocument? {
        services.attach(context)
        app.safely(services, Unit) { newDocument() }
        return frontOf() ?: services.pluginDocuments().starting(app)
    }

    override suspend fun open(context: DocumentContext, file: FilePath): EditorDocument? {
        services.attach(context)
        val opened = withContext(Dispatchers.Main) { app.safely(services, false) { openFile(File(file.text), host) } }
        return if (opened) frontOf() else null
    }
}

/**
 * One document of a plugin tab, as a tab of the host. [documentId] is null while the tab is making the card maker's
 * editor ([PluginDocuments.starting]), until the editor reports its first document.
 */
internal class PluginDocument(private val services: StudioServices, val app: MicroApp, id: String?) : EditorDocument {
    private val host: MicroAppHost = services.hostFor(app)

    /** The plugin's id for this document; null until the editor made for it reports it. */
    var documentId: String? by mutableStateOf(id)
        private set

    /** This tab is the document [id] the card maker's editor started with. */
    fun bind(id: String) {
        documentId = id
    }

    private val entry: MicroAppDocument? get() = documentId?.let { id ->
        app.safely(services, emptyList<MicroAppDocument>()) { documents }.firstOrNull { it.id == id }
    }

    override val undo = UndoStack()

    /** Whether a step is being undone or redone, which the history's depth then follows without a new step. */
    private var stepping = false
    private var depth = 0

    /** Records a step of the host's undo for each step the plugin's history gains; clears it where the history starts over. */
    suspend fun followHistory() {
        snapshotFlow { app.safely(services, null) { history }?.undoDepth ?: 0 }.collect { now ->
            if (!stepping) {
                // Only the newest step's name is known; steps made together before (rare) share it.
                if (now > depth) {
                    val name = app.safely(services, null) { history?.undoName } ?: UNNAMED
                    repeat(now - depth) { undo.record(Step(name)) }
                }
                if (now == 0) undo.clear()
            }
            depth = now
        }
    }

    /** One step of the plugin's history, under the name the plugin gave it ("Change name"). */
    private inner class Step(override val name: String) : Edit {

        override fun apply() = move { app.history?.redo() }

        override fun revert() = move { app.history?.undo() }

        private fun move(action: () -> Unit) {
            stepping = true
            try {
                app.safely(services, Unit) { action() }
            } finally {
                stepping = false
                depth = app.history?.undoDepth ?: 0
            }
        }
    }

    override val file: FilePath? get() = null

    private companion object {
        /** The name of a step from a plugin that names none (one built against an older plugin API). */
        const val UNNAMED = "Edit card"
    }

    override val title: String get() = entry?.name ?: app.title

    override val tip: String get() = app.title

    override val dirty: Boolean get() = entry?.unsaved ?: app.safely(services, false) { hasUnsavedChanges }

    override suspend fun saveAndWait(): SaveOutcome {
        val id = documentId ?: return SaveOutcome.Saved
        val saved = runCatching { app.saveDocument(id) }.getOrElse {
            services.statusLine.show("Couldn't save $title: ${it.message}")
            false
        }
        return if (saved) SaveOutcome.Saved else SaveOutcome.NotSaved("$title was not saved")
    }

    override fun commands(): List<MenuItem> = app.safely(services, emptyList()) { menuItems }.map { item ->
        MenuItem(item.label, item.shortcut, item.icon, item.enabled) { runCatching(item.onClick) }
    }

    override fun close() {
        documentId?.let { id -> if (entry != null) app.safely(services, Unit) { closeDocument(id) } }
        services.pluginDocuments().forget(app, documentId)
    }

    @Composable
    override fun Content(modifier: Modifier) {
        // The tab shows its front document: bring this one there before it is drawn.
        val id = documentId
        remember(this, id) { if (id != null) app.safely(services, Unit) { showDocument(id) } }
        LaunchedEffect(this) { followHistory() }
        CardStudioTheme {
            Column(modifier.onKeyEvent { event -> app.safely(services, false) { onKeyEvent(event) } }) {
                Box(Modifier.weight(1f).fillMaxSize()) { app.Content(host) }
                StatusBar(null, services.statusLine)
            }
        }
    }
}

/**
 * Keeps the host's tabs and the plugins' documents the same: a document a plugin opens (from its own menu, or sending a
 * card to its editor) gets a tab, one it closes loses its tab, and the document a tab shows is the plugin's front one.
 */
@Composable
private fun PluginSync(services: StudioServices, apps: List<MicroApp>, place: PanelPlace) {
    val context = place.documents
    LaunchedEffect(apps) {
        services.attach(context)
        val registry = services.pluginDocuments()
        apps.forEach { app ->
            launch {
                var shown = emptySet<String>()
                snapshotFlow { app.safely(services, emptyList<MicroAppDocument>()) { documents }.map { it.id } }.collect { ids ->
                    ids.filter { it !in shown }.forEach { context.show(registry.of(app, it)) }
                    (shown - ids.toSet()).forEach { id -> if (registry.known(app, id)) context.close(registry.of(app, id)) }
                    shown = ids.toSet()
                }
            }
            launch {
                snapshotFlow { app.safely(services, null as String?) { frontDocument } }.collect { id ->
                    if (id != null && app.safely(services, emptyList<MicroAppDocument>()) { documents }.any { it.id == id }) {
                        context.show(registry.of(app, id))
                    }
                }
            }
        }
    }
}
