package com.isycat.cardstudio.kit.io

/**
 * The fonts, symbols and card designs a plugin draws with, kept out of its repository: one bundle in the packs' storage
 * bucket, downloaded once and cached. The plugin's `<prefix>basics.txt` ([pinPath]) names the bundle by its content, so
 * a stored bundle never changes, and lists the [folders] it holds.
 *
 * The bundle is a gzipped tar of the files under the paths [BundledFiles] reads them by (`ptcg/fonts/GillSans.ttf`).
 */
class Basics(val sha256: String, val folders: List<String>) {
    /** Where the bundle is from where the packs are, and its file name in the desktop's cache. */
    val path: String get() = "$STORED/$fileName"

    val fileName: String get() = "$sha256.bundle"

    /** Whether [path] is one of the files the bundle holds. */
    operator fun contains(path: String): Boolean = folders.any(path::startsWith)

    companion object {
        /** The bundles' folder, beside the packs' `m/` and `o/`. */
        const val STORED = "b"

        private const val SHA256 = "sha256 "
        private const val FOLDER = "folder "

        /** The file that names the bundle of the plugin whose files are under [prefix] (`ptcg/`). */
        fun pinPath(prefix: String): String = "${prefix}basics.txt"

        /** A `basics.txt`: a `sha256 <hex>` line and a `folder <path>/` line a folder; `#` starts a comment line. */
        fun parse(text: String): Basics {
            val lines = text.lines().map { it.trim() }
            return Basics(
                sha256 = lines.first { it.startsWith(SHA256) }.removePrefix(SHA256).trim(),
                folders = lines.filter { it.startsWith(FOLDER) }.map { it.removePrefix(FOLDER).trim() },
            )
        }
    }
}
