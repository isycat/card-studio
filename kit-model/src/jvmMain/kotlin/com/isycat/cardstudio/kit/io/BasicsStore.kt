package com.isycat.cardstudio.kit.io

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream

/**
 * The plugins' [Basics] bundles on this computer, in [dir]: each downloaded once, from [packs] (the address the packs
 * are kept at, null when this computer has none: HostingSettings), and read from there from then on, online or not. A bundle is checked
 * against its hash as it's downloaded and as it's read, so a damaged one is downloaded again.
 */
class BasicsStore(private val dir: File, private val packs: String?, private val download: (String) -> ByteArray = ::downloaded) {
    private val open = ConcurrentHashMap<String, Map<String, ByteArray>>()

    /** The bundle's files by path, if it's on this computer already; null when it has to be downloaded. It never waits for a download. */
    fun filesHere(basics: Basics): Map<String, ByteArray>? {
        open[basics.sha256]?.let { return it }
        val file = dir.resolve(basics.fileName)
        val bundle = file.takeIf { it.isFile }?.readBytes()?.takeIf { sha256(it) == basics.sha256 } ?: return null
        // When it was last used, for removeUnused.
        file.setLastModified(System.currentTimeMillis())
        return unpacked(bundle).also { open[basics.sha256] = it }
    }

    /** The bundle's files by path, downloaded first when it isn't on this computer. Fails when it can't be downloaded. */
    fun files(basics: Basics): Map<String, ByteArray> = filesHere(basics) ?: synchronized(this) {
        filesHere(basics) ?: run {
            fetch(basics)
            checkNotNull(filesHere(basics)) { "The downloaded fonts and designs can't be read from $dir" }
        }
    }

    /** The bundle's file on this computer, downloaded first when it isn't here. */
    fun file(basics: Basics): File {
        files(basics)
        return dir.resolve(basics.fileName)
    }

    private fun fetch(basics: Basics) {
        val address = packs?.takeIf { it.isNotBlank() }
            ?: throw IOException(
                "The card fonts and designs aren't in $dir, and there is no address to download them from (packsUrl in hosting.properties)",
            )
        val bundle = download(address.trimEnd('/') + "/" + basics.path)
        if (sha256(bundle) != basics.sha256) throw IOException("The downloaded card fonts and designs are damaged")
        dir.mkdirs()
        // Written beside it and moved into place, so a bundle that's there is whole.
        val part = File.createTempFile("download", ".part", dir)
        try {
            part.writeBytes(bundle)
            move(part, dir.resolve(basics.fileName))
        } finally {
            part.delete()
        }
        removeUnused()
    }

    private fun move(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    // Earlier versions' bundles, once no plugin has read them for a month.
    private fun removeUnused() {
        val oldest = System.currentTimeMillis() - UNUSED_AFTER.toMillis()
        dir.listFiles().orEmpty().filter { it.extension == "bundle" && it.lastModified() < oldest }.forEach { it.delete() }
    }

    companion object {
        private val UNUSED_AFTER: Duration = Duration.ofDays(30)
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val OK = 200

        /** Where the bundles are kept: `~/.cardstudio/basics`, or the folder the CARDSTUDIO_BASICS variable names. */
        val shared: BasicsStore by lazy {
            val dir = System.getenv("CARDSTUDIO_BASICS")?.takeIf { it.isNotBlank() }?.let(::File)
                ?: File(System.getProperty("user.home"), ".cardstudio/basics")
            BasicsStore(dir, HostingSettings.shared.packsUrl)
        }

        private fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        private fun unpacked(bundle: ByteArray) = Tar.files(GZIPInputStream(bundle.inputStream()).use { it.readBytes() }).toMap()

        private fun downloaded(address: String): ByteArray {
            val connection = URI(address).toURL().openConnection() as HttpURLConnection
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            try {
                if (connection.responseCode != OK) throw IOException("The server answered ${connection.responseCode}")
                return connection.inputStream.use { it.readBytes() }
            } finally {
                connection.disconnect()
            }
        }
    }
}
