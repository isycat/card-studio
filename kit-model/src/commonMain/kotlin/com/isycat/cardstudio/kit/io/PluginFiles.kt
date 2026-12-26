package com.isycat.cardstudio.kit.io

/**
 * The fonts, symbols and card designs one plugin draws with, from its bundle ([basics]). On a computer the bundle is
 * downloaded once and kept; in the browser it's fetched for each visit.
 */
expect class PluginFiles(basics: Basics) {
    /** Whether the files are here, so [read] doesn't wait. */
    val here: Boolean

    /** Fetches the files where they aren't [here]. Fails, with why, when they can't be fetched. */
    suspend fun load()

    /** The paths of the files, once they're [here]. */
    val paths: Set<String>

    /**
     * The file at [path] (`ptcg/designs/designs.tsv`), or null when the bundle has none. On a computer, reading before the
     * bundle is [here] downloads it, and fails when it can't be downloaded; in the browser, [load] comes first.
     */
    fun read(path: String): ByteArray?
}
