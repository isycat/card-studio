package com.isycat.cardstudio.cards

import com.isycat.editormodule.extension.EditorDocument
import toolkit.files.FilePath

/*
 * What a card editor asks the program it runs in for, beyond the editor module host's own calls. The program provides
 * them as services (ModuleDeclarations.service), and an editor leaves out what needs one that isn't there.
 */

/** The program's file dialogs. Files chosen in a browser are copied into its own files, and a file saved is downloaded. */
interface FileQuestions {
    /** Asks for one of the files [patterns] match (`*.png`), or [several]; none where the person cancels. */
    suspend fun open(title: String, description: String, patterns: List<String>, from: FilePath?, several: Boolean = false): List<FilePath>

    /**
     * Asks where to save a file, offering [suggested] (its directory and name), then has [write] write it there. Returns
     * the file, or null where the person cancels. What [write] throws is thrown on.
     */
    suspend fun save(title: String, description: String, suggested: FilePath, write: suspend (FilePath) -> Unit): FilePath?

    /** Asks for a directory, starting at [from]; null where the person cancels, or there are none to choose. */
    suspend fun directory(title: String, from: FilePath?): FilePath?

    /** Whether [reveal] can show a file: not in a browser. */
    val canReveal: Boolean

    /** Shows [file] in the system's file manager. */
    suspend fun reveal(file: FilePath)
}

/** What the program does with its documents, for an editor's own file menu. */
interface DocumentCommands {
    /** Asks for a file to open, as the program's Open does. */
    fun open()

    fun save(document: EditorDocument)

    fun saveAs(document: EditorDocument)

    /** Closes [document], asking about its unsaved work first. */
    fun close(document: EditorDocument)
}

/** The sheet the program prints cards from. */
interface CardSheet {
    /** Adds the cards in [file], a saved card file, after the ones on the sheet, and shows the sheet. */
    suspend fun add(file: FilePath)
}
