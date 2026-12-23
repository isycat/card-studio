package com.isycat.cardstudio.kit.io

/**
 * The files a program carries with it, like a plugin's resources: on the desktop, read from its jar as they're asked
 * for; in the browser, fetched from the site before they're needed and kept. A plugin's [Basics] are read the same way,
 * from their downloaded bundle.
 */
expect object BundledFiles {
    /**
     * The file at [path] (`ptcg/designs/designs.tsv`), or null when there's none. On the desktop, reading one of a
     * plugin's [Basics] before their bundle is here downloads it, and fails when it can't be downloaded.
     */
    fun read(path: String): ByteArray?
}
