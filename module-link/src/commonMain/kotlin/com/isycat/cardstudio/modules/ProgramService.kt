@file:Suppress("MagicNumber") // The numbers name the calls and shapes in a message.

package com.isycat.cardstudio.modules

import com.isycat.editormodule.services.MessageReader
import com.isycat.editormodule.services.MessageWriter
import com.isycat.editormodule.services.ServiceCalls
import com.isycat.editormodule.services.ServiceCodec
import com.isycat.editormodule.services.call
import toolkit.appshell.keys.KeyChord

/** What a program does for a module it loaded: the calls of the module's DocumentContext, and what it is told of the module's documents. */
@Suppress("TooManyFunctions") // One for each call of DocumentContext that a module can make.
interface ProgramService {
    /** What [document] shows now. */
    suspend fun changed(document: Long, state: DocumentFacts)

    /** What the menu of [document] holds now. */
    suspend fun menuChanged(document: Long, menu: List<MenuFacts>)

    /** A key pressed in the view of [document] that nothing there took. */
    suspend fun key(document: Long, key: KeyChord)

    /** Shows [document], which the module made itself, in a tab in front. */
    suspend fun show(document: OpenedDocument)

    /** Brings the tab of [document] to the front. */
    suspend fun bringForward(document: Long)

    suspend fun open(file: String)

    suspend fun showStart()

    suspend fun quickSearch()

    suspend fun openPreferences(page: String?)

    suspend fun chooseDirectory()

    /** Closes the tab of [document], its unsaved work dropped. */
    suspend fun close(document: Long)

    /** Tells the person [notice], over the window that shows [document]. */
    suspend fun tell(notice: NoticeFacts, document: Long?)

    suspend fun putAway(notice: Long)

    /** The shape the pointer has over the view of [document], by the name of a system's pointer, and whether a field there is typed in. */
    suspend fun viewed(document: Long, pointer: String, typing: Boolean)

    // The clipboard is the program's: a module has no window to own one.

    suspend fun clipboardText(): String?

    suspend fun setClipboardText(text: String?)

    suspend fun clipboardFiles(): List<String>

    /** Puts [files] on the clipboard, with [text] for a program that takes no files. */
    suspend fun setClipboardFiles(files: List<String>, text: String?)

    /** A line for the program's log, [level] by its name in Log.Level. */
    suspend fun log(level: String, line: String, detail: String?)
}

class NoticeFacts(val id: Long, val text: String, val about: String, val tone: String, val goes: Boolean, val actions: List<String>)

object ProgramServiceCodec : ServiceCodec<ProgramService> {
    override val id = "com.isycat.cardstudio.modules.ProgramService"
    override val version = 2

    @Suppress("TooManyFunctions") // One for each call.
    override fun client(calls: ServiceCalls): ProgramService = object : ProgramService {
        override suspend fun changed(document: Long, state: DocumentFacts) = calls.call(0, {
            long(document)
            document(state)
        }) {}
        override suspend fun menuChanged(document: Long, menu: List<MenuFacts>) = calls.call(1, {
            long(document)
            menu(menu)
        }) {}
        override suspend fun key(document: Long, key: KeyChord) = calls.call(2, {
            long(document)
            key(key)
        }) {}
        override suspend fun show(document: OpenedDocument) = calls.call(3, { opened(document) }) {}
        override suspend fun bringForward(document: Long) = calls.call(4, { long(document) }) {}
        override suspend fun open(file: String) = calls.call(5, { string(file) }) {}
        override suspend fun showStart() = calls.call(6, {}) {}
        override suspend fun quickSearch() = calls.call(7, {}) {}
        override suspend fun openPreferences(page: String?) = calls.call(8, { text(page) }) {}
        override suspend fun chooseDirectory() = calls.call(9, {}) {}
        override suspend fun close(document: Long) = calls.call(10, { long(document) }) {}
        override suspend fun tell(notice: NoticeFacts, document: Long?) = calls.call(11, {
            notice(notice)
            maybe(document) { long(it) }
        }) {}
        override suspend fun putAway(notice: Long) = calls.call(12, { long(notice) }) {}
        override suspend fun log(level: String, line: String, detail: String?) = calls.call(13, {
            string(level)
            string(line)
            text(detail)
        }) {}
        override suspend fun viewed(document: Long, pointer: String, typing: Boolean) = calls.call(14, {
            long(document)
            string(pointer)
            boolean(typing)
        }) {}
        override suspend fun clipboardText() = calls.call(15, {}) { text() }
        override suspend fun setClipboardText(text: String?) = calls.call(16, { text(text) }) {}
        override suspend fun clipboardFiles() = calls.call(17, {}) { texts() }
        override suspend fun setClipboardFiles(files: List<String>, text: String?) = calls.call(18, {
            texts(files)
            text(text)
        }) {}
    }

    @Suppress("CyclomaticComplexMethod") // One branch for each call.
    override suspend fun dispatch(service: ProgramService, method: Int, request: MessageReader, reply: MessageWriter) = with(request) {
        when (method) {
            0 -> service.changed(long(), document())
            1 -> service.menuChanged(long(), menu())
            2 -> service.key(long(), key())
            3 -> service.show(opened())
            4 -> service.bringForward(long())
            5 -> service.open(string())
            6 -> service.showStart()
            7 -> service.quickSearch()
            8 -> service.openPreferences(text())
            9 -> service.chooseDirectory()
            10 -> service.close(long())
            11 -> service.tell(notice(), maybe { long() })
            12 -> service.putAway(long())
            13 -> service.log(string(), string(), text())
            14 -> service.viewed(long(), string(), boolean())
            15 -> reply.text(service.clipboardText())
            16 -> service.setClipboardText(text())
            17 -> reply.texts(service.clipboardFiles())
            18 -> service.setClipboardFiles(texts(), text())
            else -> error("the call $method is not known")
        }
    }

    private fun MessageWriter.notice(notice: NoticeFacts) {
        long(notice.id)
        string(notice.text)
        string(notice.about)
        string(notice.tone)
        boolean(notice.goes)
        texts(notice.actions)
    }

    private fun MessageReader.notice() = NoticeFacts(long(), string(), string(), string(), boolean(), texts())

    private fun MessageWriter.key(key: KeyChord) {
        int(key.key)
        boolean(key.control)
        boolean(key.shift)
        boolean(key.alt)
        boolean(key.macControl)
        maybe(key.then) { key(it) }
    }

    private fun MessageReader.key(): KeyChord = KeyChord(int(), boolean(), boolean(), boolean(), boolean(), maybe { key() })
}
