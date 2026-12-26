package com.isycat.cardstudio.kit.io

actual class PluginFiles actual constructor(private val basics: Basics) {
    actual val here: Boolean get() = BasicsStore.shared.filesHere(basics) != null

    actual suspend fun load() {
        BasicsStore.shared.files(basics)
    }

    actual val paths: Set<String> get() = BasicsStore.shared.files(basics).keys

    actual fun read(path: String): ByteArray? = BasicsStore.shared.files(basics)[path]
}
