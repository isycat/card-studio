package com.isycat.cardstudio.modules.loader

import com.isycat.cardstudio.cards.FileQuestions
import com.isycat.cardstudio.modules.Link
import com.isycat.cardstudio.modules.entry.serve
import com.isycat.editormodule.Log
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.extension.FileDocumentType
import com.isycat.editormodule.host.systemHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.plus
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import toolkit.files.FilePath
import toolkit.files.FileStore
import toolkit.files.Product
import toolkit.ui.Notice
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.reflect.KClass
import kotlin.time.Duration.Companion.seconds

internal class Program(override val scope: CoroutineScope) :
    DocumentContext,
    FileQuestions {
    val shown = ArrayList<EditorDocument>()
    val notices = ArrayList<Notice>()
    var saveTo: FilePath? = null
    override val log = Log()
    override fun show(document: EditorDocument) {
        shown += document
    }

    override fun close(document: EditorDocument) {
        shown -= document
    }

    override fun tell(notice: Notice, from: EditorDocument?) = notices.add(notice)

    override fun <T : Any> shared(type: KClass<T>, make: () -> T): T = make()

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> service(type: KClass<T>): T? = (this as Any).takeIf(type::isInstance) as T?

    override suspend fun open(title: String, description: String, patterns: List<String>, from: FilePath?, several: Boolean) =
        emptyList<FilePath>()

    override suspend fun save(title: String, description: String, suggested: FilePath, write: suspend (FilePath) -> Unit): FilePath? =
        saveTo?.also { write(it) }

    override suspend fun directory(title: String, from: FilePath?): FilePath? = null
    override val canReveal = false
    override suspend fun reveal(file: FilePath) = Unit
}

internal class Setting(val program: Program, val module: LoadedModule, val directory: FilePath) {
    val type: FileDocumentType = module.cards.single()
    val files: FileStore get() = systemHost.files

    suspend fun file(name: String, text: String) = directory.resolve(name).also { files.write(it, text.encodeToByteArray()) }
    suspend fun text(file: FilePath) = files.read(file).decodeToString()
}

/** Runs [test] on the program's thread, the module on [thread], or the same one. */
internal fun loadedModule(thread: CoroutineContext = EmptyCoroutineContext, test: suspend Setting.() -> Unit) = runBlocking {
    Product.start("loaded-module-test", "isycat")
    val scope = CoroutineScope(coroutineContext + Job(coroutineContext[Job]))
    lateinit var module: Link
    val program = Link(scope) { module.received(it) }
    val its = scope + thread
    module = Link(its) { program.received(it) }
    serve(module, its, NotesModule())
    val files = systemHost.files
    val directory = files.temporaryDirectory("loaded-module")
    try {
        withTimeout(20.seconds) { Setting(Program(scope), LoadedModule.of(program), directory).test() }
    } finally {
        for (file in files.entries(directory)) files.delete(file.path)
        files.delete(directory)
        scope.cancel()
    }
}
