package com.isycat.cardstudio.kit.platform

/**
 * A pack's manifest, as the web app's site publishes its asset packs: each file kept once, however many names it goes by,
 * and for each pack its manifest (`m/<pack>.tsv`), every name the app asks for and where its file is kept, from where
 * the packs are. A name is kept as its [key], so the manifest carries no names. card-studio-web writes them (its :packs
 * module, and its deployPacks); [SiteFiles] reads them.
 */
class PackManifest private constructor(private val files: Map<String, String>) {
    /** Where the file [path] (a path in the pack) is kept, from where the packs are; null when the pack has nothing there. */
    fun fileFor(path: String): String? = files[key(path)]

    companion object {
        private const val FNV_OFFSET = -0x340d631b7bdddcdbL // 0xcbf29ce484222325
        private const val FNV_PRIME = 0x100000001b3L
        private const val BYTE = 0xffL
        private const val HEX = 16
        private const val DIGITS = 16

        @PublishedApi
        internal const val PIECE = 100_000

        /**
         * A manifest's text: a line a name, its [key] and where its file is separated by a tab; `#` starts a comment.
         * [between] runs after each piece of it, for a caller that pauses there.
         */
        inline fun parse(text: String, between: () -> Unit = {}): PackManifest {
            val files = HashMap<String, String>()
            var from = 0
            while (from < text.length) {
                // Whole lines, as many as end in the next piece.
                val to = text.indexOf('\n', minOf(from + PIECE, text.length)).let { if (it < 0) text.length else it + 1 }
                addTo(files, text.substring(from, to))
                from = to
                between()
            }
            return of(files)
        }

        @PublishedApi
        internal fun of(files: Map<String, String>) = PackManifest(files)

        @PublishedApi
        internal fun addTo(files: MutableMap<String, String>, lines: String) =
            lines.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.forEach { line ->
                files[line.substringBefore('\t')] = line.substringAfter('\t').trim()
            }

        /** A name's key: the 64-bit FNV-1a hash of its UTF-8, in hex. */
        fun key(path: String): String {
            var hash = FNV_OFFSET
            for (byte in path.encodeToByteArray()) hash = (hash xor (byte.toLong() and BYTE)) * FNV_PRIME
            return hash.toULong().toString(HEX).padStart(DIGITS, '0')
        }
    }
}
