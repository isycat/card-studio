package com.isycat.cardstudio.kit.io

/**
 * The fonts, symbols and card designs a plugin draws with, kept out of its repository: one bundle in the packs' storage
 * bucket, downloaded once and cached. The plugin's `basics.txt` names the bundle by its content, so a stored bundle never
 * changes, and lists the [folders] it holds; the plugin's build makes this of it.
 *
 * The bundle is a gzipped tar of the files under the paths [PluginFiles] reads them by (`ptcg/fonts/GillSans.ttf`).
 */
class Basics(val sha256: String, val folders: List<String>) {
    /** Where the bundle is from where the packs are, and its file name on a computer. */
    val path: String get() = "$STORED/$fileName"

    val fileName: String get() = "$sha256.bundle"

    companion object {
        /** The bundles' folder, beside the packs' `m/` and `o/`. */
        const val STORED = "b"
    }
}
