package com.isycat.cardstudio.modules.loader

import com.isycat.cardstudio.cards.CardSheet
import com.isycat.cardstudio.cards.DocumentCommands
import com.isycat.cardstudio.cards.FileQuestions
import com.isycat.cardstudio.modules.CardProgram
import com.isycat.cardstudio.modules.ContextFacts
import com.isycat.cardstudio.modules.DocumentFacts
import com.isycat.cardstudio.modules.MenuFacts
import com.isycat.cardstudio.modules.ModuleService
import com.isycat.cardstudio.modules.NoticeFacts
import com.isycat.cardstudio.modules.OpenedDocument
import com.isycat.cardstudio.modules.ProgramService
import com.isycat.cardstudio.modules.SavedFiles
import com.isycat.compose.ditto.NoticeAction
import com.isycat.compose.ditto.Tone
import com.isycat.editormodule.Log
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.EditorDocument
import kotlinx.coroutines.launch
import toolkit.appshell.keys.KeyChord
import toolkit.files.FilePath
import toolkit.ui.Notice

/** What a loaded module asks of the program, answered through [context]. On the interface's thread. */
@Suppress("TooManyFunctions") // One for each call a module makes.
internal class ProgramAnswers(val context: DocumentContext, private val module: ModuleService, private val files: SavedFiles) :
    ProgramService {
    private val documents = HashMap<Long, LoadedDocument>()
    private val notices = HashMap<Long, Notice>()

    /** What the module told of a document before the program had it. */
    private val early = HashMap<Long, MutableList<(LoadedDocument) -> Unit>>()

    val cards = CardAnswers()

    fun facts() = ContextFacts(context.preferences?.let(::preferencesPlace), cards.services())

    /** The program's document for [opened], one the module opened. */
    fun opened(opened: OpenedDocument): LoadedDocument =
        documents[opened.id] ?: LoadedDocument.opened(opened, module, context).also { add(opened, it) }

    fun add(opened: OpenedDocument, document: LoadedDocument) {
        documents[opened.id] = document
        document.whenClosed {
            documents.remove(opened.id)
            early.remove(opened.id)
        }
        document.arrived(opened)
        early.remove(opened.id)?.forEach { it(document) }
    }

    private fun tell(document: Long, what: (LoadedDocument) -> Unit) {
        val open = documents[document]
        if (open != null) what(open) else early.getOrPut(document) { ArrayList() } += what
    }

    override suspend fun changed(document: Long, state: DocumentFacts) = tell(document) { it.state = state }

    override suspend fun menuChanged(document: Long, menu: List<MenuFacts>) = tell(document) { it.menu = menu }

    override suspend fun key(document: Long, key: KeyChord) {
        documents[document]?.keys?.trySend(key)
    }

    override suspend fun show(document: OpenedDocument) = context.show(opened(document))

    override suspend fun bringForward(document: Long) {
        documents[document]?.let(context::show)
    }

    override suspend fun open(file: String) {
        context.open(FilePath.of(file))
    }

    override suspend fun showStart() = context.showStart()

    override suspend fun quickSearch() = context.quickSearch()

    override suspend fun openPreferences(page: String?) = context.openPreferences(page)

    override suspend fun chooseDirectory() = context.chooseDirectory()

    override suspend fun close(document: Long) {
        documents[document]?.let(context::close)
    }

    override suspend fun tell(notice: NoticeFacts, document: Long?) {
        val actions = notice.actions.mapIndexed { action, label ->
            NoticeAction(label) { context.scope.launch { module.noticeAction(notice.id, action) } }
        }
        val shown = Notice(notice.text, notice.about, Tone.valueOf(notice.tone), notice.goes, actions)
        notices[notice.id] = shown
        context.tell(shown, document?.let(documents::get))
    }

    override suspend fun putAway(notice: Long) {
        notices.remove(notice)?.let(context::putAway)
    }

    override suspend fun viewed(document: Long, pointer: String, typing: Boolean) = tell(document) {
        it.pointer = pointer
        it.typing = typing
    }

    override suspend fun clipboardText(): String? = ProgramClipboard.text

    override suspend fun setClipboardText(text: String?) = ProgramClipboard.put(text)

    override suspend fun clipboardFiles(): List<String> = ProgramClipboard.files

    override suspend fun setClipboardFiles(files: List<String>, text: String?) = ProgramClipboard.put(files, text)

    override suspend fun log(level: String, line: String, detail: String?) = when (Log.Level.valueOf(level)) {
        Log.Level.INFO -> context.log.info(line)
        Log.Level.WARNING -> context.log.warning(line, detail)
        Log.Level.ERROR -> context.log.error(if (detail == null) line else "$line\n$detail")
    }

    /** The program's file dialogs, document commands and card sheet, where it has them. */
    inner class CardAnswers : CardProgram {
        private val questions get() = context.service(FileQuestions::class)
        private val commands get() = context.service(DocumentCommands::class)
        private val sheet get() = context.service(CardSheet::class)

        fun services() = listOfNotNull(
            CardProgram.QUESTIONS.takeIf { questions != null },
            CardProgram.REVEAL.takeIf { questions?.canReveal == true },
            CardProgram.COMMANDS.takeIf { commands != null },
            CardProgram.SHEET.takeIf { sheet != null },
        )

        override suspend fun askOpen(
            title: String,
            description: String,
            patterns: List<String>,
            from: String?,
            several: Boolean,
        ): List<String> = questions?.open(title, description, patterns, from?.let(FilePath::of), several).orEmpty().map { it.text }

        override suspend fun askSave(title: String, description: String, suggested: String, write: Long): String? =
            questions?.save(title, description, FilePath.of(suggested)) { files.write(write, it.text) }?.text

        override suspend fun askDirectory(title: String, from: String?): String? =
            questions?.directory(title, from?.let(FilePath::of))?.text

        override suspend fun reveal(file: String) {
            questions?.reveal(FilePath.of(file))
        }

        override suspend fun openAny() {
            commands?.open()
        }

        override suspend fun save(document: Long) = command(document) { save(it) }

        override suspend fun saveAs(document: Long) = command(document) { saveAs(it) }

        override suspend fun close(document: Long) = command(document) { close(it) }

        private fun command(document: Long, run: DocumentCommands.(EditorDocument) -> Unit) {
            commands?.run(documents[document] ?: return)
        }

        override suspend fun addToSheet(file: String) {
            sheet?.add(FilePath.of(file))
        }
    }
}
