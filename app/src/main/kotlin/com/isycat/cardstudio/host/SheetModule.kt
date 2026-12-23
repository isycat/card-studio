package com.isycat.cardstudio.host

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.ProjectFile
import com.isycat.cardstudio.io.ProjectIo
import com.isycat.cardstudio.ui.CardList
import com.isycat.cardstudio.ui.CardStudioTheme
import com.isycat.cardstudio.ui.DragGhostHost
import com.isycat.cardstudio.ui.ExportButton
import com.isycat.cardstudio.ui.ExportDialogHost
import com.isycat.cardstudio.ui.SettingsPanel
import com.isycat.cardstudio.ui.SheetKeys
import com.isycat.cardstudio.ui.SheetPreview
import com.isycat.cardstudio.ui.SheetScreen
import com.isycat.cardstudio.ui.StatusBar
import com.isycat.compose.components.LocalScrollKeys
import com.isycat.compose.components.ScrollKeys
import com.isycat.compose.components.StatusBubbleHost
import com.isycat.compose.components.clearFocusOnPress
import com.isycat.editormodule.Command
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.DocumentSnapshot
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.extension.EditorExtension
import com.isycat.editormodule.extension.EditorExtensionHost
import com.isycat.editormodule.extension.EditorModuleApi
import com.isycat.editormodule.extension.FileDocumentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import toolkit.appshell.keys.KeyAction
import toolkit.files.FilePath
import toolkit.files.FileStore
import toolkit.ui.model.Edit
import toolkit.ui.model.UndoStack
import java.io.File

/** The print sheet: `.cshproj` projects (and the older `.chproj`) as documents, one tab each. */
class SheetModule(private val services: StudioServices) : EditorExtension {
    override val id = "cardstudio.sheet"
    override val name = "Print sheet"
    override val apiVersion = EditorModuleApi.VERSION

    override fun install(host: EditorExtensionHost) {
        host.files(SheetType(services))
        host.keys(SheetKeys.declared)
    }
}

/** The kind of file a sheet is saved as. */
class SheetType(private val services: StudioServices) : FileDocumentType {
    override val id = "cardstudio.sheet"
    override val name = "cardSTUDIO projects"
    override val icon = Icons.Default.GridView
    override val extensions = listOf(ProjectFile.EXTENSION)

    // The older extension opens, and saves as the current one beside it.
    override val imports = listOf(ProjectFile.OLD_EXTENSION)

    override fun new(context: DocumentContext): EditorDocument {
        services.attach(context)
        return SheetDocument(services, services.newState(), untitledName = null)
    }

    override suspend fun open(context: DocumentContext, file: FilePath): EditorDocument {
        services.attach(context)
        val projectFile = File(file.text)
        val opened = withContext(Dispatchers.IO) { ProjectIo.read(projectFile) }
        val state = services.newState().apply { open(opened.project, projectFile) }
        state.status =
            if (opened.failures.isEmpty()) {
                "Opened ${file.name}"
            } else {
                "Opened ${file.name}, but ${opened.failures.size} image(s) are missing: ${opened.failures.joinToString("; ")}"
            }
        services.dialogs.rememberProject(projectFile)
        return SheetDocument(services, state)
    }

    override suspend fun recover(context: DocumentContext, copy: FilePath, file: FilePath?): EditorDocument {
        services.attach(context)
        val project = withContext(Dispatchers.IO) { ProjectIo.read(File(copy.text)).project }
        val state = services.newState().apply { open(project, file?.let { File(it.text) }) }
        state.markUnsaved()
        return SheetDocument(services, state)
    }
}

/**
 * A project on the sheet as a document of the host: the host owns its tab, its save prompts, its undo and its keys; the
 * sheet's own screen draws what's in it.
 */
class SheetDocument(val services: StudioServices, val state: AppState, private val untitledName: String? = null) : EditorDocument {
    val actions = services.actionsFor(state)

    override val undo = UndoStack()

    init {
        // Each entry the project's own history makes becomes a step of the host's undo, which takes it back through the
        // project's history.
        state.onHistoryRecorded = { name -> undo.record(HistoryStep(name)) }
        state.onHistoryCleared = { undo.clear() }
    }

    /** One entry of the project's history, under the name the edit gave it ("Add cards"). */
    private inner class HistoryStep(override val name: String) : Edit {
        override fun apply() = state.redo()

        override fun revert() = state.undo()
    }

    override val file: FilePath
        get() = FilePath.of(
            state.projectFile?.absolutePath ?: File("${untitledName ?: state.projectName}.${ProjectFile.EXTENSION}").absolutePath,
        )

    override val untitled: Boolean get() = state.projectFile?.let { !ProjectIo.savesInPlace(it) } ?: true

    override val title: String get() = state.projectName

    override val dirty: Boolean get() = state.dirty

    override fun snapshot(): DocumentSnapshot {
        val project = state.project
        val revision = state.currentRevision
        var replaced = emptyMap<LayerImage, LayerImage>()
        return object : DocumentSnapshot {
            override suspend fun write(files: FileStore, file: FilePath) {
                replaced = withContext(Dispatchers.IO) { ProjectIo.write(project, File(file.text)) }
            }

            override fun savedAs(file: FilePath) {
                val saved = File(file.text)
                state.saved(saved, revision, replaced)
                services.dialogs.rememberProject(saved)
                state.status = "Saved ${file.name}"
            }
        }
    }

    override fun perform(command: Command): Boolean = when (command) {
        Command.COPY -> true.also { actions.copySelected() }
        Command.CUT -> true.also { actions.cutSelected() }
        Command.PASTE -> true.also { actions.paste() }
        Command.DELETE -> true.also { actions.removeSelected() }
        Command.SELECT_ALL -> true.also { actions.selectAll() }
        else -> false
    }

    override val keyActions: List<KeyAction>
        get() = SheetKeys.actions(actions, actions.view)

    @Composable
    override fun Content(modifier: Modifier) {
        LaunchedEffect(state) {
            // New projects start laid out as the last one in front was.
            snapshotFlow {
                Triple(state.frame, state.spacing, state.anchor)
            }.collect { (f, s, a) -> services.prefs.rememberLayout(f, s, a) }
        }
        SheetScreen(actions, modifier)
    }
}
