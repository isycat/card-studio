package com.isycat.cardstudio.kit.editor

import com.isycat.cardstudio.generator.GeneratorHost
import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.cardstudio.kit.io.absoluteFile
import com.isycat.cardstudio.kit.io.absolutePath
import com.isycat.cardstudio.kit.io.isDirectory
import com.isycat.cardstudio.kit.io.isFile
import com.isycat.cardstudio.kit.io.localFile
import com.isycat.cardstudio.kit.io.path
import com.isycat.cardstudio.kit.platform.PrefsStore
import com.isycat.cardstudio.kit.platform.platformPrefs
import com.isycat.cardstudio.kit.platform.propertiesFile

/**
 * A card editor's own preferences, kept in [store]: the cards opened lately and the folders last used. A desktop plugin
 * keeps them in `preferences.properties` in the folder cardSTUDIO gives it ([of]); the browser in its local storage.
 */
class PluginPrefs(private val store: PrefsStore) {
    /** Preferences kept in [file], headed by [comment] saying whose they are. */
    constructor(file: LocalFile, comment: String = "cardSTUDIO plugin preferences") : this(propertiesFile(file, comment))

    /** Cards opened or saved lately, newest first, leaving out any that have since gone. */
    val recentCards: List<LocalFile>
        get() = store[RECENT_CARDS].orEmpty().lines().filter { it.isNotBlank() }.mapNotNull(::localFile).filter { it.isFile }

    /** Puts [card] at the top of [recentCards]. */
    fun rememberCard(card: LocalFile) {
        val file = card.absoluteFile
        val list = (listOf(file) + recentCards.filter { it.absoluteFile != file }).take(MAX_RECENT)
        store[RECENT_CARDS] = list.joinToString("\n") { it.path }
    }

    var cardDir: LocalFile?
        get() = folder("cards")
        set(value) = setFolder("cards", value)

    var artDir: LocalFile?
        get() = folder("art")
        set(value) = setFolder("art", value)

    var exportDir: LocalFile?
        get() = folder("export")
        set(value) = setFolder("export", value)

    var importDir: LocalFile?
        get() = folder("import")
        set(value) = setFolder("import", value)

    /** The folder last used for [name] (a game's own, like its frames), or null when there's none or it has gone. */
    fun folder(name: String): LocalFile? = store["$FOLDER$name"]?.let(::localFile)?.takeIf { it.isDirectory }

    /** Remembers [dir] as the folder for [name], or forgets it with null. */
    fun setFolder(name: String, dir: LocalFile?) {
        store["$FOLDER$name"] = dir?.absolutePath
    }

    companion object {
        const val FILE_NAME = "preferences.properties"
        private const val RECENT_CARDS = "cards.recent"
        private const val FOLDER = "dir."
        private const val MAX_RECENT = 8

        /**
         * The preferences of the generator [id] in [host]: in [FILE_NAME] in its folder, headed by [comment], or where
         * the shell gives it no folder (the browser), where the platform keeps a program's settings.
         */
        fun of(host: GeneratorHost, id: String, comment: String): PluginPrefs =
            host.configDir?.let { localFile(it, FILE_NAME) }?.let { PluginPrefs(it, comment) } ?: PluginPrefs(platformPrefs(id))
    }
}
