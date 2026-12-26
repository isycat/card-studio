package com.isycat.cardstudio.kit.io

import com.isycat.cardstudio.kit.platform.PackSite

actual class PluginFiles actual constructor(private val basics: Basics) {
    private var fetched: Map<String, ByteArray>? = null

    private val files: Map<String, ByteArray> get() = checkNotNull(fetched) { "The card fonts and designs haven't been fetched" }

    actual val here: Boolean get() = fetched != null

    actual val paths: Set<String> get() = files.keys

    actual suspend fun load() {
        if (fetched == null) fetched = PackSite.bundle(basics)
    }

    actual fun read(path: String): ByteArray? = files[path]
}
