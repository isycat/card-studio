@file:Suppress("MagicNumber") // The numbers name the calls and shapes in a message.

package com.isycat.cardstudio.modules

import com.isycat.editormodule.services.MessageReader
import com.isycat.editormodule.services.MessageWriter
import com.isycat.editormodule.services.ServiceCalls
import com.isycat.editormodule.services.ServiceCodec
import com.isycat.editormodule.services.call

/** A module's card files as pictures: its CardFileType's cards, for a program to print. */
interface CardPictures {
    /** The cards in [file], of the file type [type]. */
    suspend fun cards(type: String, file: String): CardsFacts

    /** The picture of layer [layer] of card [card] of [cards], as CardLayer.pixels gives it. */
    suspend fun pixels(cards: Long, card: Int, layer: Int): ByteArray
}

class CardsFacts(val id: Long, val cards: List<CardFacts>)

class CardFacts(val name: String, val layers: List<LayerFacts>)

class LayerFacts(val tag: String, val widthPx: Int, val heightPx: Int)

object CardPicturesCodec : ServiceCodec<CardPictures> {
    override val id = "com.isycat.cardstudio.modules.CardPictures"
    override val version = 1

    override fun client(calls: ServiceCalls): CardPictures = object : CardPictures {
        override suspend fun cards(type: String, file: String) = calls.call(0, {
            string(type)
            string(file)
        }) {
            CardsFacts(long(), list { CardFacts(string(), list { LayerFacts(string(), int(), int()) }) })
        }

        override suspend fun pixels(cards: Long, card: Int, layer: Int) = calls.call(1, {
            long(cards)
            int(card)
            int(layer)
        }) { bytes() }
    }

    override suspend fun dispatch(service: CardPictures, method: Int, request: MessageReader, reply: MessageWriter) = with(request) {
        when (method) {
            0 -> service.cards(string(), string()).let { cards ->
                reply.long(cards.id)
                reply.list(cards.cards) { card ->
                    string(card.name)
                    list(card.layers) {
                        string(it.tag)
                        int(it.widthPx)
                        int(it.heightPx)
                    }
                }
            }
            1 -> reply.bytes(service.pixels(long(), int(), int()))
            else -> error("the call $method is not known")
        }
    }
}

/** The program's FileQuestions, DocumentCommands and CardSheet, for a module's card editors. */
interface CardProgram {
    suspend fun askOpen(title: String, description: String, patterns: List<String>, from: String?, several: Boolean): List<String>

    /** Asks where to save, then has the module's [SavedFiles] write the file as [write]. */
    suspend fun askSave(title: String, description: String, suggested: String, write: Long): String?

    suspend fun askDirectory(title: String, from: String?): String?

    suspend fun reveal(file: String)

    suspend fun openAny()

    suspend fun save(document: Long)

    suspend fun saveAs(document: Long)

    suspend fun close(document: Long)

    suspend fun addToSheet(file: String)

    companion object {
        // What a program has of them (ContextFacts.services). REVEAL: its FileQuestions can show a file.
        const val QUESTIONS = "FileQuestions"
        const val REVEAL = "FileQuestions.reveal"
        const val COMMANDS = "DocumentCommands"
        const val SHEET = "CardSheet"
    }
}

object CardProgramCodec : ServiceCodec<CardProgram> {
    override val id = "com.isycat.cardstudio.modules.CardProgram"
    override val version = 1

    @Suppress("TooManyFunctions") // One for each call.
    override fun client(calls: ServiceCalls): CardProgram = object : CardProgram {
        override suspend fun askOpen(title: String, description: String, patterns: List<String>, from: String?, several: Boolean) =
            calls.call(0, {
                string(title)
                string(description)
                texts(patterns)
                text(from)
                boolean(several)
            }) { texts() }

        override suspend fun askSave(title: String, description: String, suggested: String, write: Long) = calls.call(1, {
            string(title)
            string(description)
            string(suggested)
            long(write)
        }) { text() }

        override suspend fun askDirectory(title: String, from: String?) = calls.call(2, {
            string(title)
            text(from)
        }) { text() }
        override suspend fun reveal(file: String) = calls.call(3, { string(file) }) {}
        override suspend fun openAny() = calls.call(4, {}) {}
        override suspend fun save(document: Long) = calls.call(5, { long(document) }) {}
        override suspend fun saveAs(document: Long) = calls.call(6, { long(document) }) {}
        override suspend fun close(document: Long) = calls.call(7, { long(document) }) {}
        override suspend fun addToSheet(file: String) = calls.call(8, { string(file) }) {}
    }

    @Suppress("CyclomaticComplexMethod") // One branch for each call.
    override suspend fun dispatch(service: CardProgram, method: Int, request: MessageReader, reply: MessageWriter) = with(request) {
        when (method) {
            0 -> reply.texts(service.askOpen(string(), string(), texts(), text(), boolean()))
            1 -> reply.text(service.askSave(string(), string(), string(), long()))
            2 -> reply.text(service.askDirectory(string(), text()))
            3 -> service.reveal(string())
            4 -> service.openAny()
            5 -> service.save(long())
            6 -> service.saveAs(long())
            7 -> service.close(long())
            8 -> service.addToSheet(string())
            else -> error("the call $method is not known")
        }
    }
}

/** The files a module writes once the program asked where ([CardProgram.askSave]). */
interface SavedFiles {
    /** Writes to [file] what was to be saved as [write]. */
    suspend fun write(write: Long, file: String)
}

object SavedFilesCodec : ServiceCodec<SavedFiles> {
    override val id = "com.isycat.cardstudio.modules.SavedFiles"
    override val version = 1

    override fun client(calls: ServiceCalls): SavedFiles = object : SavedFiles {
        override suspend fun write(write: Long, file: String) = calls.call(0, {
            long(write)
            string(file)
        }) {}
    }

    override suspend fun dispatch(service: SavedFiles, method: Int, request: MessageReader, reply: MessageWriter) {
        require(method == 0) { "the call $method is not known" }
        service.write(request.long(), request.string())
    }
}
