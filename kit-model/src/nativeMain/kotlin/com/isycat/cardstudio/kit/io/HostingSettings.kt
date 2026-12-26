package com.isycat.cardstudio.kit.io

import toolkit.files.Disk
import toolkit.files.FileKind

/**
 * Where the plugins' storage is: `~/.cardstudio/hosting.properties`, which the owner of the site puts there. No build or
 * repository has the address, so the plugins can be published without it.
 */
class HostingSettings(text: String) {
    private val values: Map<String, String> =
        text.lines().map { it.trim() }.filter { it.isNotEmpty() && it[0] != '#' && it[0] != '!' }.associate {
            it.substringBefore('=').trim() to it.substringAfter('=', "").trim().replace("\\:", ":").replace("\\=", "=")
        }

    /** `packsUrl=`: the address the packs and the [Basics] bundles are kept at. */
    val packsUrl: String? get() = values["packsUrl"]?.takeIf { it.isNotEmpty() }

    /** `site=`: the web app's address, where card links open. */
    val site: String? get() = values["site"]?.takeIf { it.isNotEmpty() }

    companion object {
        /** This computer's. */
        val shared: HostingSettings by lazy {
            val file = SETTINGS.resolve("hosting.properties")
            HostingSettings(if (Disk.kind(file) == FileKind.FILE) Disk.read(file).decodeToString() else "")
        }
    }
}
