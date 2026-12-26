package com.isycat.cardstudio.kit.editor

import com.isycat.cardstudio.kit.io.environmentVariable
import com.isycat.cardstudio.kit.io.fileInside
import com.isycat.cardstudio.kit.io.writeFile
import toolkit.files.FileKind
import toolkit.files.FilePath
import toolkit.files.FileStore
import toolkit.files.shown

/**
 * Where a game's card frames are kept: in a folder that holds `assets` (the original frames), `assets-hq` (better ones,
 * read first) or both. It's the folder [chosen] in the editor, then the plugin's [own]; null in the browser, which reads
 * the frames from the site's packs. A folder of frames has [holds] in it, and the environment [variable] names one more,
 * for working on the plugin.
 */
class FramesFolder(private val own: FilePath?, private val holds: String, private val variable: String) {
    /** Whether a folder can be chosen. */
    val canChoose: Boolean get() = own != null

    /** The folder chosen in the editor, or null. It's kept in a file of the plugin's own, as cards are printed without an editor too. */
    var chosen: FilePath?
        get() = own?.let { fileInside(it, KEPT_IN) }?.decodeToString()?.trim()?.takeIf { it.isNotEmpty() }?.let(FilePath::of)
        set(value) {
            own?.let { writeFile(it.resolve(KEPT_IN), value?.shown.orEmpty().encodeToByteArray()) }
        }

    /** The folders the frames are read from, first first. */
    fun folders(): List<FilePath> = listOfNotNull(chosen, own).distinct().flatMap { listOf(it.resolve(HQ_FRAMES), it.resolve(FRAMES)) } +
        listOfNotNull(environmentVariable(variable)?.takeIf { it.isNotBlank() }?.let(FilePath::of))

    /** Whether [folder] holds card frames. */
    suspend fun holdsFrames(folder: FilePath, files: FileStore): Boolean =
        listOf(HQ_FRAMES, FRAMES).any { files.kind(folder.resolve("$it/$holds")) == FileKind.DIRECTORY }

    companion object {
        const val FRAMES = "assets"
        const val HQ_FRAMES = "assets-hq"
        private const val KEPT_IN = "frames-folder.txt"
    }
}
