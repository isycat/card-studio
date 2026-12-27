package com.isycat.cardstudio.kit.testing

import androidx.compose.ui.ImageComposeScene
import com.isycat.cardstudio.cards.CardSheet
import com.isycat.cardstudio.cards.DocumentCommands
import com.isycat.cardstudio.cards.FileQuestions
import com.isycat.editormodule.Log
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.EditorDocument
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import toolkit.files.FilePath
import toolkit.ui.Notice
import kotlin.reflect.KClass

/**
 * The program a card editor runs in, for a test: it keeps what the editor opened, told and sent, and answers its file
 * questions with [picked] and [savedAs]. Its work runs at once, but for reading files ([settled] waits for that).
 */
class TestProgram :
    DocumentContext,
    FileQuestions,
    CardSheet,
    DocumentCommands {
    val documents = mutableListOf<EditorDocument>()
    val opened = mutableListOf<FilePath>()
    val notices = mutableListOf<Notice>()
    val sheet = mutableListOf<FilePath>()

    /** The files the next questions are answered with. */
    var picked: List<FilePath> = emptyList()
    var savedAs: FilePath? = null

    /** The file name the last question for one offered. */
    var suggested: FilePath? = null
        private set

    private val shared = HashMap<KClass<*>, Any>()

    override val log = Log()
    override val scope = CoroutineScope(Dispatchers.Unconfined + Job())

    /** Waits until everything the editor started is done. */
    suspend fun settled() {
        while (true) {
            val running = scope.coroutineContext.job.children.toList()
            if (running.isEmpty()) return
            running.joinAll()
        }
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> shared(type: KClass<T>, make: () -> T): T = shared.getOrPut(type, make) as T

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> service(type: KClass<T>): T? = (this as Any).takeIf(type::isInstance) as T?

    override fun open(file: FilePath): EditorDocument? {
        opened += file
        return null
    }

    override fun show(document: EditorDocument) {
        documents += document
    }

    override fun close(document: EditorDocument) {
        documents -= document
    }

    override fun tell(notice: Notice, from: EditorDocument?): Boolean = notices.add(notice)

    override suspend fun open(
        title: String,
        description: String,
        patterns: List<String>,
        from: FilePath?,
        several: Boolean,
    ): List<FilePath> = picked

    override suspend fun save(title: String, description: String, suggested: FilePath, write: suspend (FilePath) -> Unit): FilePath? {
        this.suggested = suggested
        return savedAs?.also { write(it) }
    }

    override suspend fun directory(title: String, from: FilePath?): FilePath? = picked.firstOrNull()

    override val canReveal get() = true

    override suspend fun reveal(file: FilePath) = Unit

    override fun open() = Unit

    override fun save(document: EditorDocument) = Unit

    override fun saveAs(document: EditorDocument) = Unit

    override suspend fun add(file: FilePath) {
        sheet += file
    }
}

/** For a test that makes pictures or paths without a window: Compose has its graphics once its first scene is made. */
fun useComposeGraphics() = ImageComposeScene(1, 1).close()
