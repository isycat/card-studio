package com.isycat.cardstudio.kit.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.KeyEvent
import com.isycat.cardstudio.generator.CardSheet
import com.isycat.cardstudio.generator.Generator
import com.isycat.cardstudio.generator.GeneratorCard
import com.isycat.cardstudio.generator.GeneratorHistory
import com.isycat.cardstudio.generator.GeneratorHost
import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.cardstudio.plugin.MicroApp
import com.isycat.cardstudio.plugin.MicroAppDocument
import com.isycat.cardstudio.plugin.MicroAppFileType
import com.isycat.cardstudio.plugin.MicroAppHost
import com.isycat.cardstudio.plugin.MicroAppMenuItem
import com.isycat.cardstudio.plugin.PluginCard
import com.isycat.cardstudio.plugin.PluginLayer
import com.isycat.cardstudio.plugin.UndoHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * [generator] as a tab of the desktop app: the plugin API's microapp, which a card plugin's [com.isycat.cardstudio.plugin.Plugin]
 * lists. What the app offers it ([MicroAppHost]) is handed on as a [GeneratorHost]: its status bar, its folder, and the
 * project's sheet.
 */
class GeneratorMicroApp(val generator: Generator) : MicroApp {
    override val id: String get() = generator.id
    override val title: String get() = generator.title

    // The app keeps one host per tab for as long as it runs; so is its generator host kept, which a generator can tell
    // its own session by.
    private var adapted: DesktopHost? = null

    private fun hostFor(host: MicroAppHost): GeneratorHost = adapted?.takeIf { it.app === host } ?: DesktopHost(host).also { adapted = it }

    @Composable
    override fun Icon() = generator.Icon()

    override val tabIcon get() = generator.tabIcon

    @Composable
    override fun Content(host: MicroAppHost) = generator.Content(hostFor(host))

    override fun onKeyEvent(event: KeyEvent): Boolean = generator.onKeyEvent(event)

    override val menuItems: List<MicroAppMenuItem>
        get() = generator.menuItems.map { MicroAppMenuItem(it.label, it.onClick, it.shortcut, it.icon, it.enabled) }

    private var undo: Pair<GeneratorHistory, UndoHistory>? = null

    override val history: UndoHistory?
        get() {
            val own = generator.history ?: return null
            return undo?.takeIf { it.first === own }?.second ?: UndoAdapter(own).also { undo = own to it }
        }

    override val hasUnsavedChanges: Boolean get() = generator.hasUnsavedChanges

    override val documentName: String? get() = generator.documentName

    override suspend fun saveChanges(): Boolean = generator.saveChanges()

    override val documents: List<MicroAppDocument>
        get() = generator.documents.map { MicroAppDocument(it.id, it.name, it.unsaved, it.closable) }

    override val frontDocument: String? get() = generator.frontDocument

    override fun showDocument(id: String) = generator.showDocument(id)

    override fun newDocument() = generator.newDocument()

    override fun closeDocument(id: String) = generator.closeDocument(id)

    override suspend fun saveDocument(id: String): Boolean = generator.saveDocument(id)

    override val fileTypes: List<MicroAppFileType>
        get() = generator.cardFileExtensions.map { MicroAppFileType(it, generator.title) }

    override fun openFile(file: File, host: MicroAppHost): Boolean = generator.openCardFile(file, hostFor(host))

    override suspend fun sheetCards(file: File, host: MicroAppHost): List<PluginCard> {
        val cards = generator.sheetCards(file, hostFor(host))
        return withContext(Dispatchers.Default) { cards.map { it.toPluginCard() } }
    }
}

private class UndoAdapter(private val history: GeneratorHistory) : UndoHistory {
    override val canUndo: Boolean get() = history.canUndo
    override val canRedo: Boolean get() = history.canRedo
    override val undoDepth: Int get() = history.undoDepth
    override val undoName: String? get() = history.undoName

    override fun undo() = history.undo()

    override fun redo() = history.redo()
}

/**
 * [this], the desktop app's host for a tab, as a generator sees it: its status bar, its folder, the project's sheet, and
 * the app's own card files.
 */
fun MicroAppHost.asGeneratorHost(): GeneratorHost = DesktopHost(this)

/** The desktop app's [MicroAppHost] as a generator sees it. */
private class DesktopHost(val app: MicroAppHost) : GeneratorHost {
    override fun showStatus(message: String) = app.showStatus(message)

    override val configDir: LocalFile get() = app.configDir

    override val sheet: CardSheet =
        object : CardSheet {
            override suspend fun addCard(card: GeneratorCard) {
                val plugin = withContext(Dispatchers.Default) { card.toPluginCard() }
                app.addCard(plugin)
            }
        }

    override fun writeCardFile(file: LocalFile, card: GeneratorCard) = app.writeCardFile(file, card.toPluginCard())
}

/** [this] as the plugin API's card: each layer's image as an AWT image. */
fun GeneratorCard.toPluginCard(): PluginCard = PluginCard(name, layers.map { PluginLayer(it.tag, it.image.toAwtImage(), it.source) })
