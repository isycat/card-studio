package com.isycat.cardstudio.kit.io

actual object BundledFiles {
    private val files = HashMap<String, ByteArray>()

    actual fun read(path: String): ByteArray? = files[path]

    /** Whether [path] has been fetched and kept. */
    fun has(path: String): Boolean = files.containsKey(path)

    /**
     * Where the shell keeps the font text falls back on where nothing else has one: the browser has no system fonts to
     * fall back on, so the web app brings one.
     */
    const val FALLBACK_FONT = "fonts/fallback.ttf"

    /** Keeps [bytes] as the file at [path], as fetched from the site. */
    fun keep(path: String, bytes: ByteArray) {
        files[path] = bytes
    }
}
