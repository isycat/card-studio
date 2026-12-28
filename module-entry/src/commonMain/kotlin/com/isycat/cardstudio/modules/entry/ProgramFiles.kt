package com.isycat.cardstudio.modules.entry

import com.isycat.cardstudio.cards.CardSheet
import com.isycat.cardstudio.cards.DocumentCommands
import com.isycat.cardstudio.cards.FileQuestions
import com.isycat.cardstudio.modules.CardProgram
import com.isycat.cardstudio.modules.SavedFiles
import com.isycat.editormodule.extension.EditorDocument
import kotlinx.coroutines.CancellationException
import toolkit.files.FilePath
import kotlin.reflect.KClass

/** The program's file dialogs, document commands and card sheet, where it [has] them. */
internal class ProgramFiles(private val has: List<String>, private val program: CardProgram) : SavedFiles {
    lateinit var context: ProgramContext

    private class Write(val run: suspend (FilePath) -> Unit) {
        var problem: Throwable? = null
    }

    private val writes = HashMap<Long, Write>()
    private var next = 0L

    fun service(type: KClass<*>): Any? = when (type) {
        FileQuestions::class -> questions.takeIf { CardProgram.QUESTIONS in has }
        DocumentCommands::class -> commands.takeIf { CardProgram.COMMANDS in has }
        CardSheet::class -> sheet.takeIf { CardProgram.SHEET in has }
        else -> null
    }

    override suspend fun write(write: Long, file: String) {
        val its = requireNotNull(writes[write]) { "nothing is to be saved as $write" }
        try {
            its.run(FilePath.of(file))
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (@Suppress("TooGenericExceptionCaught") problem: Throwable) {
            its.problem = problem
            throw problem
        }
    }

    private val questions = object : FileQuestions {
        override suspend fun open(
            title: String,
            description: String,
            patterns: List<String>,
            from: FilePath?,
            several: Boolean,
        ): List<FilePath> = program.askOpen(title, description, patterns, from?.text, several).map(FilePath::of)

        override suspend fun save(title: String, description: String, suggested: FilePath, write: suspend (FilePath) -> Unit): FilePath? {
            val id = ++next
            val its = Write(write)
            writes[id] = its
            try {
                return program.askSave(title, description, suggested.text, id)?.let(FilePath::of)
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (@Suppress("TooGenericExceptionCaught") failed: Exception) {
                throw its.problem ?: failed
            } finally {
                writes -= id
            }
        }

        override suspend fun directory(title: String, from: FilePath?): FilePath? =
            program.askDirectory(title, from?.text)?.let(FilePath::of)
        override val canReveal: Boolean = CardProgram.REVEAL in has
        override suspend fun reveal(file: FilePath) = program.reveal(file.text)
    }

    private val commands = object : DocumentCommands {
        override fun open() = context.post { program.openAny() }

        override fun save(document: EditorDocument) = on(document) { save(it) }

        override fun saveAs(document: EditorDocument) = on(document) { saveAs(it) }

        override fun close(document: EditorDocument) = on(document) { close(it) }

        private fun on(document: EditorDocument, command: suspend CardProgram.(Long) -> Unit) {
            val id = context.idOf(document) ?: return
            context.post { program.command(id) }
        }
    }

    private val sheet = object : CardSheet {
        override suspend fun add(file: FilePath) = program.addToSheet(file.text)
    }
}
