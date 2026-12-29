package com.isycat.cardstudio.kit.io

import com.isycat.cardstudio.kit.pictures.SiteLoading
import com.isycat.cardstudio.kit.platform.Backoff
import com.isycat.cardstudio.kit.platform.PackManifest
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import toolkit.files.Disk
import toolkit.files.FileKind
import toolkit.files.FilePath
import toolkit.shell.Web
import kotlin.time.Duration.Companion.seconds

/**
 * The asset packs on this computer: each file is fetched from [packs], the packs' address, the first time a card needs it, and
 * kept in [dir] under the packs' own name for it. That name is of its content, so games and names that share a file keep one.
 */
class PackStore(private val dir: FilePath, packs: String, private val download: (String) -> ByteArray? = { Web.get(it, TIMEOUT_MS) }) {
    private val packs = packs.trimEnd('/') + "/"
    private val thread: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(AT_ONCE)
    private val turn = Mutex()
    private val manifests = HashMap<String, PackManifest>()
    private val fetching = HashMap<String, Mutex>()

    /** The file at [path] in [pack], tried until the packs answer; null when the pack has none. */
    suspend fun file(pack: String, path: String): ByteArray? = withContext(thread) {
        val kept = manifest(pack).fileFor(path) ?: return@withContext null
        // Two cards that ask for a file at once wait for one download.
        val own = turn.withLock { fetching.getOrPut(kept) { Mutex() } }
        own.withLock { here(kept) ?: SiteLoading.during { fetched(kept) }.also { Disk.write(dir.resolve(kept), it) } }
    }

    private fun here(file: String): ByteArray? = dir.resolve(file).takeIf { Disk.kind(it) == FileKind.FILE }?.let(Disk::read)

    /** The pack's list of files: the packs' own, asked for once while the program runs, or without them the one kept last. */
    private suspend fun manifest(pack: String): PackManifest = turn.withLock {
        manifests.getOrPut(pack) {
            val file = "m/$pack.tsv"
            val new = SiteLoading.during { download(address(file)) }
            if (new != null) Disk.write(dir.resolve(file), new)
            PackManifest.parse(
                (
                    new ?: here(file) ?: SiteLoading.during {
                        fetched(file)
                    }.also { Disk.write(dir.resolve(file), it) }
                    ).decodeToString(),
            )
        }
    }

    /** [file] from the packs, asked for again until they give it: after a wait that grows, or as the person asks. */
    private suspend fun fetched(file: String): ByteArray {
        var failures = 0
        while (true) {
            download(address(file))?.let {
                SiteLoading.reached(true)
                return it
            }
            SiteLoading.reached(false)
            withTimeoutOrNull(Backoff.waitSeconds(++failures).seconds) { SiteLoading.retried() }
        }
    }

    private fun address(file: String) = packs + file.split('/').joinToString("/", transform = ::escaped)

    companion object {
        /** This computer's, in `~/.cardstudio/packs`; null when its settings name no address. */
        val shared: PackStore? by lazy {
            val dir = settingsFolder?.resolve("packs")
            HostingSettings.shared.packsUrl?.let { address -> dir?.let { PackStore(it, address) } }
        }

        private const val TIMEOUT_MS = 30_000
        private const val AT_ONCE = 4
    }
}

private val PLAIN = (('a'..'z') + ('A'..'Z') + ('0'..'9')).toSet() + setOf('-', '_', '.', '~')

/** [part] of an address with every character that means something there written as itself. */
private fun escaped(part: String): String = buildString {
    for (byte in part.encodeToByteArray()) {
        val character = (byte.toInt() and BYTE).toChar()
        if (character in PLAIN) {
            append(character)
        } else {
            append('%').append((byte.toInt() and BYTE).toString(HEX).uppercase().padStart(2, '0'))
        }
    }
}

private const val BYTE = 0xff
private const val HEX = 16
