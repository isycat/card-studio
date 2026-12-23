package com.isycat.cardstudio.kit.io

import java.io.File
import java.util.Properties

/**
 * Where the web app and its storage are, for the desktop: `~/.cardstudio/hosting.properties`, which the owner of the
 * site puts there. No build or repository has the addresses, so the plugins can be published without them.
 */
class HostingSettings(file: File) {
    private val properties = Properties().apply { file.takeIf { it.isFile }?.reader()?.use(::load) }

    /** `packsUrl=`: the address the packs and the [Basics] bundles are kept at. */
    val packsUrl: String? get() = value("packsUrl")

    /** `site=`: the web app's address, where card links open. Without one the desktop offers no Copy link. */
    val site: String? get() = value("site")

    private fun value(name: String): String? = properties.getProperty(name)?.trim()?.takeIf { it.isNotEmpty() }

    companion object {
        /** This computer's. */
        val shared: HostingSettings by lazy { HostingSettings(File(System.getProperty("user.home"), ".cardstudio/hosting.properties")) }
    }
}
