package com.isycat.cardstudio.kit.editor

import toolkit.files.FilePath
import toolkit.files.Preferences
import toolkit.files.shown

/** The choices one game's editor keeps between runs: the folders last used and how its panels lie. [store] is the program's, null where it keeps none. */
class CardPrefs(private val store: Preferences?, private val game: String) {
    // What was chosen in this run, for a program that keeps nothing.
    private val chosen = HashMap<String, String>()

    operator fun get(key: String): String? = (chosen[key] ?: store?.read("$game.$key"))?.takeIf { it.isNotEmpty() }

    operator fun set(key: String, value: String?) {
        chosen[key] = value.orEmpty()
        store?.write("$game.$key", value.orEmpty())
    }

    /** The folder last used for [name] ([PICTURES], a game's own, like its frames), or null when there's none. */
    fun folder(name: String): FilePath? = get("$FOLDER$name")?.let(FilePath::of)

    /** Remembers [folder] as the folder for [name], or forgets it with null. */
    fun setFolder(name: String, folder: FilePath?) = set("$FOLDER$name", folder?.shown)

    companion object {
        const val PICTURES = "art"
        const val EXPORTS = "export"
        const val IMPORTS = "import"

        /** How the panels lie. */
        const val PANELS = "panels"
        private const val FOLDER = "dir."
    }
}
