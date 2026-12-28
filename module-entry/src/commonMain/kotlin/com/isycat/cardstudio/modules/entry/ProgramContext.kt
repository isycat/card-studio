package com.isycat.cardstudio.modules.entry

import com.isycat.cardstudio.modules.NoticeFacts
import com.isycat.cardstudio.modules.ProgramService
import com.isycat.editormodule.Log
import com.isycat.editormodule.LogWriter
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.host.systemHost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import toolkit.files.FilePath
import toolkit.files.FileStore
import toolkit.files.Preferences
import toolkit.ui.Notice
import kotlin.reflect.KClass

/** The program as the module's documents see it, and the documents by the numbers the program knows them by. */
@Suppress("TooManyFunctions") // The members of DocumentContext.
internal class ProgramContext(
    override val preferences: Preferences?,
    private val program: ProgramService,
    private val services: ProgramFiles,
    override val scope: CoroutineScope,
    module: String,
) : DocumentContext {
    override val files: FileStore get() = systemHost.files

    override val log: Log = Log(
        file = object : LogWriter {
            override fun write(level: Log.Level, line: String, detail: String?) = post { log(level.name, "$module: $line", detail) }
        },
    )

    private val served = LinkedHashMap<Long, ServedDocument>()
    private val notices = LinkedHashMap<Long, Notice>()
    private var next = 0L

    init {
        services.context = this
    }

    /** Asks the program for [call]. What is asked first arrives first. */
    fun post(call: suspend ProgramService.() -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                program.call()
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (@Suppress("TooGenericExceptionCaught") problem: Exception) {
                println("The program refused a call: ${problem.message}")
            }
        }
    }

    fun byId(id: Long): ServedDocument = requireNotNull(served[id]) { "the document $id is closed" }

    /** The number of [document]; null where the program doesn't have it. */
    fun idOf(document: EditorDocument): Long? = served.values.firstOrNull { it.document === document }?.id

    fun served(document: EditorDocument): ServedDocument =
        served.values.firstOrNull { it.document === document } ?: ServedDocument(++next, document, this).also { served[it.id] = it }

    fun tellAll() = served.values.forEach { it.tell() }

    fun closed(id: Long) {
        served.remove(id)?.close()
    }

    override fun open(file: FilePath): EditorDocument? {
        post { open(file.text) }
        return null
    }

    override fun show(document: EditorDocument) {
        val known = idOf(document)
        if (known != null) post { bringForward(known) } else post { show(served(document).opened()) }
    }

    override fun close(document: EditorDocument) {
        idOf(document)?.let { post { close(it) } }
    }

    override fun showStart() = post { showStart() }

    override fun quickSearch() = post { quickSearch() }

    override fun openPreferences(page: String?) = post { openPreferences(page) }

    override fun chooseDirectory() = post { chooseDirectory() }

    override fun tell(notice: Notice, from: EditorDocument?): Boolean {
        val id = ++next
        notices[id] = notice
        // The program shows one at a time: those before it are gone but for the last few.
        while (notices.size > NOTICES_KEPT) notices.remove(notices.keys.first())
        val facts = NoticeFacts(id, notice.text, notice.about, notice.tone.name, notice.goes, notice.actions.map { it.text })
        val document = from?.let(::idOf)
        post { tell(facts, document) }
        return true
    }

    override fun putAway(notice: Notice) {
        val id = notices.entries.firstOrNull { it.value === notice }?.key ?: return
        notices -= id
        post { putAway(id) }
    }

    fun noticeAction(notice: Long, action: Int) {
        notices[notice]?.actions?.getOrNull(action)?.onClick?.invoke()
    }

    private val shared = HashMap<KClass<*>, Any>()

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> shared(type: KClass<T>, make: () -> T): T = shared.getOrPut(type, make) as T

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> service(type: KClass<T>): T? = services.service(type) as T?

    private companion object {
        const val NOTICES_KEPT = 16
    }
}

/** The preferences the program keeps at [place]. */
internal expect fun preferencesAt(place: String): Preferences

/** Has the module draw in the fonts the program ships in its [directory], or the system's for those [failed] hears of. */
internal expect fun readFonts(directory: FilePath, failed: (String, Exception) -> Unit)
