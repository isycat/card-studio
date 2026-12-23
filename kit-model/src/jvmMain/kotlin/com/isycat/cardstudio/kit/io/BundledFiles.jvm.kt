package com.isycat.cardstudio.kit.io

import java.util.Optional
import java.util.concurrent.ConcurrentHashMap

actual object BundledFiles {
    private val pins = ConcurrentHashMap<String, Optional<Basics>>()

    actual fun read(path: String): ByteArray? {
        val basics = basics(path.substringBefore('/') + "/")?.takeIf { path in it } ?: return resource(path)
        return BasicsStore.shared.files(basics)[path] ?: resource(path)
    }

    /** The [Basics] of the plugin whose files are under [prefix] (`ptcg/`), or null when it has none. */
    fun basics(prefix: String): Basics? = pins.computeIfAbsent(prefix) {
        Optional.ofNullable(resource(Basics.pinPath(prefix))?.decodeToString()?.let(Basics::parse))
    }.orElse(null)

    private fun resource(path: String): ByteArray? = BundledFiles::class.java.classLoader.getResourceAsStream(path)?.use { it.readBytes() }
}
