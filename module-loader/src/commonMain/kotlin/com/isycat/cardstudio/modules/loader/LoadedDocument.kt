package com.isycat.cardstudio.modules.loader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import com.isycat.cardstudio.modules.DocumentFacts
import com.isycat.cardstudio.modules.HistoryFacts
import com.isycat.cardstudio.modules.MenuFacts
import com.isycat.cardstudio.modules.ModuleService
import com.isycat.cardstudio.modules.OpenedDocument
import com.isycat.cardstudio.modules.Still
import com.isycat.editormodule.Command
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.DocumentSnapshot
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.extension.SaveOutcome
import com.isycat.editormodule.services.ServiceFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import toolkit.appshell.keys.KeyChord
import toolkit.files.FilePath
import toolkit.files.FileStore
import toolkit.ui.LocalInterfaceSize
import toolkit.ui.MenuItem
import toolkit.ui.model.DocumentHistory
import toolkit.ui.model.HistoryStep
import kotlin.time.Duration.Companion.milliseconds

/** A document of a loaded module, as the program shows it: the module holds it, and tells of each change of its [state]. */
@Suppress("TooManyFunctions") // The members of EditorDocument.
internal class LoadedDocument private constructor(
    first: DocumentFacts,
    icon: ImageVector?,
    private val opened: Deferred<OpenedDocument>,
    private val module: ModuleService,
    val context: DocumentContext,
) : EditorDocument {
    /** What the document shows, as the module told last. */
    var state by mutableStateOf(first)
    var menu by mutableStateOf(emptyList<MenuFacts>())

    override var icon by mutableStateOf(icon)
        private set

    /** What never changes of it, once the module has it. */
    private var facts by mutableStateOf<OpenedDocument?>(null)

    /** The keys pressed in its view that it left to the program. */
    val keys = Channel<KeyChord>(Channel.UNLIMITED)

    /** Its view in the program, once it was shown: the platform's own ([LoadedView]). */
    var view: Any? = null

    /** What is drawn behind it ([LoadedModule.background]). */
    var background: @Composable (Modifier) -> Modifier = { it }

    /** In a page: whether its tab is in front, read as the view is hidden. */
    var inFront = false

    /** In a page: a picture of the view, shown while the view itself is hidden under something of the program's. */
    var still by mutableStateOf<ImageBitmap?>(null)

    private var hidden = false

    /** Asks for [still], for the view to be hidden after. It is waited for only shortly: a module that is busy sends it later. */
    suspend fun holdStill() {
        hidden = true
        val asked = ask { id ->
            val picture = still(id)
            if (picture != null && hidden) still = picture.image()
        }
        withTimeoutOrNull(STILL_WITHIN) { asked.join() }
    }

    /** The view shows again. */
    fun dropStill() {
        hidden = false
        still = null
    }

    private fun Still.image(): ImageBitmap {
        val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
        return Image.makeRaster(info, pixels, info.minRowBytes).toComposeImageBitmap()
    }

    /** The pointer's shape over the view, and whether a field in it is typed in, as the module told last. */
    var pointer by mutableStateOf("default")
    var typing by mutableStateOf(false)

    /** How often the program gave the view the keyboard. */
    var keyboardAsked by mutableIntStateOf(0)
        private set

    private val ends = ArrayList<() -> Unit>()

    /** Runs [end] as the document closes. */
    fun whenClosed(end: () -> Unit) {
        ends += end
    }

    fun arrived(opened: OpenedDocument) {
        facts = opened
        state = opened.state
        icon = opened.icon
        menu = opened.menu
    }

    /** Asks the module for [call] with the document's id. What is asked first is done first. */
    fun ask(call: suspend ModuleService.(Long) -> Unit): Job = context.scope.launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            module.call(opened.await().id)
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (@Suppress("TooGenericExceptionCaught") problem: Exception) {
            failed(problem)
        }
    }

    /** The answer to [call] with the document's id. */
    suspend fun <T> answer(call: suspend ModuleService.(Long) -> T): T = module.call(opened.await().id)

    /** Logs [problem], with the stack trace the module sent for a failure of its own. */
    fun failed(problem: Throwable) {
        val line = "$title: ${problem.message}"
        if (problem is ServiceFailure) context.log.error("$line\n${problem.detail}") else context.log.error(line, problem)
    }

    override val file: FilePath? get() = state.file?.let(FilePath::of)
    override val untitled: Boolean get() = state.untitled
    override val title: String get() = state.title
    override val tip: String? get() = state.tip
    override val dirty: Boolean get() = state.dirty
    override val editor: String? get() = facts?.editor
    override val dropPatterns: List<String> get() = facts?.dropPatterns.orEmpty()

    override fun dropped(files: List<FilePath>): Boolean {
        ask { dropped(it, files.map(FilePath::text)) }
        return true
    }

    override fun perform(command: Command): Boolean {
        ask { perform(it, command.id) }
        return true
    }

    override fun commands(): List<MenuItem> = menu.items(emptyList())

    private fun List<MenuFacts>.items(menu: List<Int>): List<MenuItem> = mapIndexed { place, entry ->
        val path = menu + place
        MenuItem(
            entry.label, entry.shortcut, entry.icon, entry.enabled, entry.checked, entry.children?.items(path),
            entry.searchAs, entry.tip, entry.detail, entry.header, entry.deletes,
        ) { ask { choose(it, path) } }
    }

    private class Step(override val name: String) : HistoryStep

    private val steps = object : DocumentHistory {
        private val now: HistoryFacts? get() = state.history
        override val canUndo get() = now?.canUndo == true
        override val canRedo get() = now?.canRedo == true
        override val savedAt get() = now?.savedAt ?: -1
        override val history get() = now?.done.orEmpty().map(::Step)
        override val future get() = now?.undone.orEmpty().map(::Step)
        override val undoLabel get() = now?.undoLabel.orEmpty()
        override val redoLabel get() = now?.redoLabel.orEmpty()
        override fun undo() = nextUndo.also { ask { undo(it) } }
        override fun redo() = nextRedo.also { ask { redo(it) } }
        override fun jumpTo(depth: Int) {
            ask { jump(it, depth) }
        }
    }

    override val undo: DocumentHistory? get() = steps.takeIf { state.history != null }

    override fun snapshot(): DocumentSnapshot? = if (facts?.taken == true) Taken(copy = false) else null

    override fun crashCopy(): DocumentSnapshot? = if (facts?.copied == true) Taken(copy = true) else null

    /**
     * The document's content as the module takes it now, in the order of what else is asked of it. The module writes the
     * files. Nothing here waits for the interface's thread: as the system ends the program, that one waits for the copy.
     */
    private inner class Taken(private val copy: Boolean) : DocumentSnapshot {
        private val before = state
        private val id = context.scope.async(Dispatchers.Default, CoroutineStart.UNDISPATCHED) { answer { take(it, copy) } }
        override var said: String? = null

        override suspend fun write(files: FileStore, file: FilePath) {
            said = answer { write(id.await(), file.text) }
            if (copy) ask { drop(id.await()) }
        }

        override fun savedAs(file: FilePath) {
            // As the module is about to tell, so the program need not wait to know that nothing is unsaved.
            val edited = state.history != before.history || (!before.dirty && state.dirty)
            state = state.copy(file = file.text, untitled = false, dirty = edited)
            ask {
                savedAs(id.await(), file.text)
                drop(id.await())
            }
        }
    }

    override suspend fun saveAndWait(): SaveOutcome = saved(null)

    override suspend fun saveAndWait(file: FilePath): SaveOutcome = saved(file)

    private suspend fun saved(file: FilePath?): SaveOutcome =
        answer { save(it, file?.text) }?.let(SaveOutcome::NotSaved) ?: SaveOutcome.Saved

    override fun discard() {
        ask { discard(it) }
    }

    override fun close() {
        for (end in ends) end()
        keys.close()
        ask { close(it) }
    }

    override fun takeKeyboard() {
        keyboardAsked++
        ask { focus(it) }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val chosen = LocalInterfaceSize.current
        LaunchedEffect(chosen) { answer { interfaceSize(chosen) } }
        // The view gives up the top of its place to a notice: its foot is always where the place's is.
        Box(background(modifier).drawBehind { still?.let { drawImage(it, Offset(0f, size.height - it.height)) } }) {
            LoadedView(this@LoadedDocument, Modifier.fillMaxSize())
        }
    }

    companion object {
        private val STILL_WITHIN = 200.milliseconds

        fun opened(opened: OpenedDocument, module: ModuleService, context: DocumentContext) =
            LoadedDocument(opened.state, opened.icon, CompletableDeferred(opened), module, context)

        /** A document that is never saved, which the module is making; it would be saved as [file]. */
        fun new(file: FilePath, icon: ImageVector, made: Deferred<OpenedDocument>, module: ModuleService, context: DocumentContext) =
            LoadedDocument(
                DocumentFacts(file.text, untitled = true, file.nameWithoutExtension, null, dirty = false, null),
                icon,
                made,
                module,
                context,
            )
    }
}

/** The view of [document], which the module draws itself, in the place [modifier] gives it. */
@Composable
internal expect fun LoadedView(document: LoadedDocument, modifier: Modifier)

/** Where [preferences] are, for the module to read the same ones. */
internal expect fun preferencesPlace(preferences: toolkit.files.Preferences): String
