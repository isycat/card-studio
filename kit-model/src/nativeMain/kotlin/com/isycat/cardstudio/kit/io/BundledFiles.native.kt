package com.isycat.cardstudio.kit.io

import com.isycat.cardstudio.kit.platform.ConcurrentMap
import com.isycat.cardstudio.kit.platform.getOrPut
import toolkit.files.Disk
import toolkit.files.FileKind
import toolkit.files.programDirectory

/** The files beside the program, by their paths in it: what the plugins' resources are in a native program. */
actual object BundledFiles {
    private class Pin(val basics: Basics?)

    private val pins = ConcurrentMap<String, Pin>()

    actual fun read(path: String): ByteArray? {
        val basics = basics(path.substringBefore('/') + "/")?.takeIf { path in it } ?: return shipped(path)
        return BasicsStore.shared.files(basics)[path] ?: shipped(path)
    }

    /** The [Basics] of the plugin whose files are under [prefix] (`ptcg/`), or null when it has none. */
    fun basics(prefix: String): Basics? = pins.getOrPut(prefix) {
        Pin(shipped(Basics.pinPath(prefix))?.decodeToString()?.let(Basics::parse))
    }.basics

    private fun shipped(path: String): ByteArray? =
        programDirectory()?.resolve(path)?.takeIf { Disk.kind(it) == FileKind.FILE }?.let(Disk::read)
}
