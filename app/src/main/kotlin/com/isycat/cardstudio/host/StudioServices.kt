package com.isycat.cardstudio.host

import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.StatusLine
import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.io.Dialogs
import com.isycat.cardstudio.io.FileTypes
import com.isycat.cardstudio.plugin.Exporter
import com.isycat.cardstudio.plugin.MicroApp
import com.isycat.cardstudio.plugin.MicroAppHost
import com.isycat.cardstudio.plugins.PluginManager
import com.isycat.cardstudio.ui.Actions
import com.isycat.cardstudio.ui.AppSettings
import com.isycat.cardstudio.ui.ExportPriorities
import com.isycat.cardstudio.ui.PngExport
import com.isycat.compose.ui.FileTypesOffer
import com.isycat.editormodule.extension.DocumentContext
import kotlinx.coroutines.CoroutineScope
import toolkit.files.FilePath

/**
 * What the app's modules share: the person's settings, the plugins loaded, the status line, and the host's document
 * context, which the first document opened hands over. [fileTypes] is the offer, under the window's bar, to open
 * cardSTUDIO's files on a double-click.
 */
class StudioServices(
    val prefs: PreferencesConfig,
    val plugins: PluginManager,
    val scope: CoroutineScope,
    val fileTypes: FileTypesOffer = FileTypes.offer(plugins, prefs),
) {
    /** The status bar's line, shared by every document. */
    val statusLine = StatusLine()

    val dialogs = Dialogs(prefs) { null }

    /** How the exports are ranked for the export button, shared by every sheet. */
    val priorities = ExportPriorities(prefs.exportPriorities) { prefs.exportPriorities = it }

    private val hosts = HashMap<String, StudioHost>()

    /** What [app] is given of the app: one host for each, for as long as the app runs. */
    fun hostFor(app: MicroApp): MicroAppHost = hosts.getOrPut(app.id) { StudioHost(this, app.id) }

    private val blank by lazy { newState() }

    /** The app's own export, which a sheet runs on its own project; here only to be ranked with the others. */
    private val png = PngExport({ frontSheet()?.state ?: blank }, dialogs)

    /** Every way to export now: the app's own, then the plugins'. */
    val exporters: List<Exporter> get() = listOf(png) + plugins.exporters.map { it.exporter }

    /** What Preferences changes. */
    val settings = AppSettings(plugins, priorities, { exporters }, fileTypes, { dialogs.pickPlugin() }) { statusLine.show(it) }

    /** Where documents are opened and shown: set when the host first asks a module's file type for a document. */
    var context: DocumentContext? = null
        private set

    fun attach(context: DocumentContext) {
        this.context = context
    }

    /** The sheet in front, if the tab in front is one. */
    fun frontSheet(): SheetDocument? = context?.documentInFront as? SheetDocument

    /** A new, empty project laid out as the person last had one. */
    fun newState(): AppState = AppState(statusLine = statusLine).apply { newProject(prefs.frame, prefs.spacing, prefs.anchor) }

    /** The actions of one sheet: what its buttons, menus and keys do to [state]. */
    fun actionsFor(state: AppState): Actions = Actions(
        state,
        dialogs,
        scope,
        plugins,
        priorities,
        ::hostFor,
        openCardFile = { file -> context?.open(FilePath.of(file.absolutePath)) != null },
        openProject = { file -> context?.open(FilePath.of(file.absolutePath)) },
        keyLabel = { key -> context?.keys(key) },
    )
}
