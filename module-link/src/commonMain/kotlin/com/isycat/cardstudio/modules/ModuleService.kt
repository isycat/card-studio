@file:Suppress("MagicNumber", "TooManyFunctions", "LongParameterList") // The numbers name the calls; the facts are what a program shows.

package com.isycat.cardstudio.modules

import androidx.compose.ui.graphics.vector.ImageVector
import com.isycat.editormodule.services.MessageReader
import com.isycat.editormodule.services.MessageWriter
import com.isycat.editormodule.services.ServiceCalls
import com.isycat.editormodule.services.ServiceCodec
import com.isycat.editormodule.services.call

/**
 * What a loaded module does for its program: opens documents, shows them and saves them. A document is named by a number
 * the module gives it. What it does with them happens on its interface's thread.
 */
interface ModuleService {
    /** What the module brings, for [program]. Asked first, once. */
    suspend fun start(program: ProgramFacts): ModuleFacts

    /** What the program has for the module's documents. Told once, before the first document. */
    suspend fun meet(context: ContextFacts)

    /** A new document of the file type [type]; null where the type makes none. */
    suspend fun new(type: String): OpenedDocument?

    /** The document of [file]; null where it is not [type]'s after all. */
    suspend fun open(type: String, file: String): OpenedDocument?

    /** The document of [file] (null: never saved) with the unsaved work kept in [copy]. */
    suspend fun recover(type: String, copy: String, file: String?): OpenedDocument?

    /**
     * The document's view as pixels, at [size], once they are others than those of picture [after] (0: none yet). They are the
     * module's memory, which the program reads before it asks again: until then nothing is drawn there. Not in a page.
     */
    suspend fun picture(document: Long, size: ViewSize, after: Long): ViewPicture

    /** What the person did in the view drawn by [picture], in order. */
    suspend fun input(document: Long, events: List<ViewInput>)

    /** Whether the view drawn by [picture] has the keyboard. */
    suspend fun focused(document: Long, focused: Boolean)

    /** In a page: the id of the document's view, an element made in [parent] at [place] the first time. */
    suspend fun view(document: Long, parent: Long, place: ViewPlace): Long

    /** Whether the document's view is on the screen. */
    suspend fun shown(document: Long, shown: Boolean)

    /** What the document's view shows now, for the program to draw where it shows something of its own over it; null before it is drawn. */
    suspend fun still(document: Long): Still?

    /** Gives the keyboard to the document's view. */
    suspend fun focus(document: Long)

    suspend fun undo(document: Long)

    suspend fun redo(document: Long)

    suspend fun jump(document: Long, depth: Int)

    /** Runs the editing command [command] on what is chosen. */
    suspend fun perform(document: Long, command: String)

    /** Runs the entry of the document's menu that [path] leads to: a place in each menu, from the outermost. */
    suspend fun choose(document: Long, path: List<Int>)

    /** Takes files dropped on the program's window. */
    suspend fun dropped(document: Long, files: List<String>)

    /** Takes the document's content as it is now, to write to a file; [copy]: the one kept in case the program fails. */
    suspend fun take(document: Long, copy: Boolean): Long

    /** Writes the content [taken] to [file]; what the person should know of it. */
    suspend fun write(taken: Long, file: String): String?

    /** The content [taken] is saved in [file], the document's file from now on. */
    suspend fun savedAs(taken: Long, file: String)

    /** The content [taken] is not needed any more. */
    suspend fun drop(taken: Long)

    /** Saves a document that writes its own file, to [file] where one was chosen: why it could not, or null. */
    suspend fun save(document: Long, file: String?): String?

    suspend fun discard(document: Long)

    suspend fun close(document: Long)

    /** The person chose action [action] of the notice [notice]. */
    suspend fun noticeAction(notice: Long, action: Int)

    /** The interface size the person chose, where 1 is the standard. */
    suspend fun interfaceSize(size: Float)
}

/** Where a view stands in its page, in CSS pixels. */
data class ViewPlace(val x: Int, val y: Int, val width: Int, val height: Int)

/** A picture of a view: rows from the top, each pixel four bytes, blue, green, red and alpha, the colours multiplied by the alpha. */
class Still(val width: Int, val height: Int, val pixels: ByteArray)

/** The program, as a module starts with it. */
class ProgramFacts(
    val product: String,
    val company: String,
    /** The program's own directory, which holds the fonts it ships; null in a page. */
    val directory: String?,
)

class ContextFacts(
    /** Where the program keeps the person's choices: a directory, or a prefix in a page; null for nowhere. */
    val preferences: String?,
    /** Which of the services in [CardProgram] the program has, by the names there. */
    val services: List<String>,
)

class ModuleFacts(
    val id: String,
    val name: String,
    val apiVersion: String,
    val types: List<TypeFacts>,
    /** The ids of the services the module provides. */
    val services: List<String>,
)

class TypeFacts(
    val id: String,
    val name: String,
    val extensions: List<String>,
    val imports: List<String>,
    val icon: ImageVector,
    /** Whether its files are cards, which [CardPictures] draws. */
    val cards: Boolean,
)

/** A document as it opened, with what of it never changes. */
class OpenedDocument(
    val id: Long,
    val state: DocumentFacts,
    val menu: List<MenuFacts>,
    /** Whether the program writes its content ([ModuleService.take]); else it saves itself. */
    val taken: Boolean,
    /** Whether a copy of its unsaved work can be kept. */
    val copied: Boolean,
    val editor: String?,
    val icon: ImageVector?,
    val dropPatterns: List<String>,
)

/** What a program shows of a document that can change. */
data class DocumentFacts(
    val file: String?,
    val untitled: Boolean,
    val title: String,
    val tip: String?,
    val dirty: Boolean,
    val history: HistoryFacts?,
)

data class HistoryFacts(
    val savedAt: Int,
    val done: List<String>,
    val undone: List<String>,
    val undoLabel: String,
    val redoLabel: String,
    val canUndo: Boolean,
    val canRedo: Boolean,
)

/** An entry of a document's menu; [label] null for a line between entries. */
class MenuFacts(
    val label: String?,
    val shortcut: String?,
    val icon: ImageVector?,
    val enabled: Boolean,
    val checked: Boolean?,
    val children: List<MenuFacts>?,
    val searchAs: String?,
    val tip: String?,
    val detail: String?,
    val header: Boolean,
    val deletes: Boolean,
)

object ModuleServiceCodec : ServiceCodec<ModuleService> {
    override val id = "com.isycat.cardstudio.modules.ModuleService"
    override val version = 3

    @Suppress("TooManyFunctions") // One for each call.
    override fun client(calls: ServiceCalls): ModuleService = object : ModuleService {
        override suspend fun start(program: ProgramFacts) = calls.call(0, {
            string(program.product)
            string(program.company)
            text(program.directory)
        }) { module() }
        override suspend fun meet(context: ContextFacts) = calls.call(22, {
            text(context.preferences)
            texts(context.services)
        }) {}
        override suspend fun new(type: String) = calls.call(1, { string(type) }) { maybe { opened() } }
        override suspend fun open(type: String, file: String) = calls.call(2, {
            string(type)
            string(file)
        }) { maybe { opened() } }
        override suspend fun recover(type: String, copy: String, file: String?) = calls.call(3, {
            string(type)
            string(copy)
            text(file)
        }) { maybe { opened() } }

        override suspend fun view(document: Long, parent: Long, place: ViewPlace) = calls.call(4, {
            long(document)
            long(parent)
            int(place.x)
            int(place.y)
            int(place.width)
            int(place.height)
        }) { long() }

        override suspend fun shown(document: Long, shown: Boolean) = calls.call(5, {
            long(document)
            boolean(shown)
        }) {}
        override suspend fun still(document: Long) = calls.call(23, { long(document) }) { maybe { Still(int(), int(), bytes()) } }
        override suspend fun focus(document: Long) = calls.call(6, { long(document) }) {}
        override suspend fun undo(document: Long) = calls.call(7, { long(document) }) {}
        override suspend fun redo(document: Long) = calls.call(8, { long(document) }) {}
        override suspend fun jump(document: Long, depth: Int) = calls.call(9, {
            long(document)
            int(depth)
        }) {}
        override suspend fun perform(document: Long, command: String) = calls.call(10, {
            long(document)
            string(command)
        }) {}
        override suspend fun choose(document: Long, path: List<Int>) = calls.call(11, {
            long(document)
            list(path) { int(it) }
        }) {}
        override suspend fun dropped(document: Long, files: List<String>) = calls.call(12, {
            long(document)
            texts(files)
        }) {}
        override suspend fun take(document: Long, copy: Boolean) = calls.call(13, {
            long(document)
            boolean(copy)
        }) { long() }
        override suspend fun write(taken: Long, file: String) = calls.call(14, {
            long(taken)
            string(file)
        }) { text() }
        override suspend fun savedAs(taken: Long, file: String) = calls.call(15, {
            long(taken)
            string(file)
        }) {}
        override suspend fun drop(taken: Long) = calls.call(16, { long(taken) }) {}
        override suspend fun save(document: Long, file: String?) = calls.call(17, {
            long(document)
            text(file)
        }) { text() }
        override suspend fun discard(document: Long) = calls.call(18, { long(document) }) {}
        override suspend fun close(document: Long) = calls.call(19, { long(document) }) {}
        override suspend fun noticeAction(notice: Long, action: Int) = calls.call(20, {
            long(notice)
            int(action)
        }) {}
        override suspend fun interfaceSize(size: Float) = calls.call(21, { float(size) }) {}
        override suspend fun picture(document: Long, size: ViewSize, after: Long) = calls.call(24, {
            long(document)
            size(size)
            long(after)
        }) { ViewPicture(long(), long(), int(), int()) }
        override suspend fun input(document: Long, events: List<ViewInput>) = calls.call(25, {
            long(document)
            list(events) { input(it) }
        }) {}
        override suspend fun focused(document: Long, focused: Boolean) = calls.call(26, {
            long(document)
            boolean(focused)
        }) {}
    }

    @Suppress("CyclomaticComplexMethod") // One branch for each call.
    override suspend fun dispatch(service: ModuleService, method: Int, request: MessageReader, reply: MessageWriter) = with(request) {
        when (method) {
            0 -> reply.module(service.start(ProgramFacts(string(), string(), text())))
            1 -> service.new(string()).let { reply.maybe(it) { opened(it) } }
            2 -> service.open(string(), string()).let { reply.maybe(it) { opened(it) } }
            3 -> service.recover(string(), string(), text()).let { reply.maybe(it) { opened(it) } }
            4 -> reply.long(service.view(long(), long(), ViewPlace(int(), int(), int(), int())))
            5 -> service.shown(long(), boolean())
            6 -> service.focus(long())
            7 -> service.undo(long())
            8 -> service.redo(long())
            9 -> service.jump(long(), int())
            10 -> service.perform(long(), string())
            11 -> service.choose(long(), list { int() })
            12 -> service.dropped(long(), texts())
            13 -> reply.long(service.take(long(), boolean()))
            14 -> reply.text(service.write(long(), string()))
            15 -> service.savedAs(long(), string())
            16 -> service.drop(long())
            17 -> reply.text(service.save(long(), text()))
            18 -> service.discard(long())
            19 -> service.close(long())
            20 -> service.noticeAction(long(), int())
            21 -> service.interfaceSize(float())
            22 -> service.meet(ContextFacts(text(), texts()))
            23 -> service.still(long()).let { still ->
                reply.maybe(still) {
                    int(it.width)
                    int(it.height)
                    bytes(it.pixels)
                }
            }
            24 -> service.picture(long(), size(), long()).let {
                reply.long(it.number)
                reply.long(it.address)
                reply.int(it.width)
                reply.int(it.height)
            }
            25 -> service.input(long(), list { input() })
            26 -> service.focused(long(), boolean())
            else -> error("the call $method is not known")
        }
    }

    private fun MessageWriter.module(module: ModuleFacts) {
        string(module.id)
        string(module.name)
        string(module.apiVersion)
        list(module.types) {
            string(it.id)
            string(it.name)
            texts(it.extensions)
            texts(it.imports)
            icon(it.icon)
            boolean(it.cards)
        }
        texts(module.services)
    }

    private fun MessageReader.module() =
        ModuleFacts(string(), string(), string(), list { TypeFacts(string(), string(), texts(), texts(), icon(), boolean()) }, texts())
}

internal fun MessageWriter.opened(document: OpenedDocument) {
    long(document.id)
    document(document.state)
    menu(document.menu)
    boolean(document.taken)
    boolean(document.copied)
    text(document.editor)
    maybe(document.icon) { icon(it) }
    texts(document.dropPatterns)
}

internal fun MessageReader.opened() = OpenedDocument(long(), document(), menu(), boolean(), boolean(), text(), maybe { icon() }, texts())

internal fun MessageWriter.document(state: DocumentFacts) {
    text(state.file)
    boolean(state.untitled)
    string(state.title)
    text(state.tip)
    boolean(state.dirty)
    maybe(state.history) {
        int(it.savedAt)
        texts(it.done)
        texts(it.undone)
        string(it.undoLabel)
        string(it.redoLabel)
        boolean(it.canUndo)
        boolean(it.canRedo)
    }
}

internal fun MessageReader.document() = DocumentFacts(
    text(),
    boolean(),
    string(),
    text(),
    boolean(),
    maybe { HistoryFacts(int(), texts(), texts(), string(), string(), boolean(), boolean()) },
)

internal fun MessageWriter.menu(menu: List<MenuFacts>): Unit = list(menu) { entry ->
    text(entry.label)
    text(entry.shortcut)
    maybe(entry.icon) { icon(it) }
    boolean(entry.enabled)
    maybe(entry.checked) { boolean(it) }
    maybe(entry.children) { menu(it) }
    text(entry.searchAs)
    text(entry.tip)
    text(entry.detail)
    boolean(entry.header)
    boolean(entry.deletes)
}

internal fun MessageReader.menu(): List<MenuFacts> = list {
    MenuFacts(
        text(), text(),
        maybe {
            icon()
        },
        boolean(), maybe { boolean() }, maybe { menu() }, text(), text(), text(), boolean(), boolean(),
    )
}

/** Whether [other] shows the same menu. */
fun List<MenuFacts>.sameAs(other: List<MenuFacts>): Boolean =
    MessageWriter().also { it.menu(this) }.toBytes().contentEquals(MessageWriter().also { it.menu(other) }.toBytes())

internal inline fun <T : Any> MessageWriter.maybe(value: T?, write: MessageWriter.(T) -> Unit) {
    boolean(value != null)
    if (value != null) write(value)
}

internal inline fun <T : Any> MessageReader.maybe(read: MessageReader.() -> T): T? = if (boolean()) read() else null

internal fun MessageWriter.text(value: String?) = maybe(value) { string(it) }

internal fun MessageReader.text(): String? = maybe { string() }

internal fun MessageWriter.texts(values: List<String>) = list(values) { string(it) }

internal fun MessageReader.texts(): List<String> = list { string() }
