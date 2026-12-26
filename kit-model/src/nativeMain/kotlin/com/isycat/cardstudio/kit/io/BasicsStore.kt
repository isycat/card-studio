package com.isycat.cardstudio.kit.io

import com.isycat.cardstudio.kit.platform.ConcurrentMap
import com.isycat.cardstudio.kit.platform.Deflate
import com.isycat.cardstudio.kit.platform.locked
import com.isycat.cardstudio.kit.platform.set
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import platform.posix.getenv
import toolkit.files.Disk
import toolkit.files.FileKind
import toolkit.files.FilePath
import toolkit.files.Sha256
import toolkit.files.programDirectory
import toolkit.files.userHome
import toolkit.shell.Web

/**
 * The plugins' [Basics] bundles on this computer: the ones shipped [beside] the program, else those in [dir], each
 * downloaded there once from [packs] (the address the packs are kept at, null when this computer has none). A bundle is
 * checked against its hash as it's downloaded and as it's read, so a damaged one is downloaded again.
 */
class BasicsStore(
    private val dir: FilePath,
    private val packs: String?,
    private val beside: FilePath? = null,
    private val download: (String) -> ByteArray? = { Web.get(it, DOWNLOAD_TIMEOUT_MS) },
) {
    private val open = ConcurrentMap<String, Map<String, ByteArray>>()

    /** The bundle's files by path, if it's on this computer already; null when it has to be downloaded. */
    fun filesHere(basics: Basics): Map<String, ByteArray>? {
        open[basics.sha256]?.let { return it }
        val bundle = listOfNotNull(beside, dir).firstNotNullOfOrNull { read(it.resolve(basics.fileName), basics) } ?: return null
        return Tar.files(gunzip(bundle)).toMap().also { open[basics.sha256] = it }
    }

    /** The bundle's files by path, downloaded first when it isn't on this computer. Fails when it can't be downloaded. */
    fun files(basics: Basics): Map<String, ByteArray> = filesHere(basics) ?: locked(this) {
        filesHere(basics) ?: run {
            fetch(basics)
            checkNotNull(filesHere(basics)) { "The downloaded fonts and designs can't be read from $dir" }
        }
    }

    private fun read(file: FilePath, basics: Basics): ByteArray? =
        file.takeIf { Disk.kind(it) == FileKind.FILE }?.let(Disk::read)?.takeIf { Sha256.hex(it) == basics.sha256 }

    private fun fetch(basics: Basics) {
        val address = checkNotNull(packs?.takeIf { it.isNotBlank() }) {
            "The card fonts and designs aren't in $dir, and there is no address to download them from (packsUrl in hosting.properties)"
        }
        val bundle = checkNotNull(download(address.trimEnd('/') + "/" + basics.path)) { "The card fonts and designs couldn't be downloaded" }
        check(Sha256.hex(bundle) == basics.sha256) { "The downloaded card fonts and designs are damaged" }
        Disk.write(dir.resolve(basics.fileName), bundle)
    }

    companion object {
        /** The bundles of the program running: beside it in `basics/`, and in `~/.cardstudio/basics` or the folder CARDSTUDIO_BASICS names. */
        val shared: BasicsStore by lazy {
            val dir = environment("CARDSTUDIO_BASICS")?.let(FilePath::of) ?: SETTINGS.resolve("basics")
            BasicsStore(dir, HostingSettings.shared.packsUrl, programDirectory()?.resolve("basics"))
        }
    }
}

/** The person's folder of the card plugins' settings, `~/.cardstudio`. */
internal val SETTINGS: FilePath by lazy { checkNotNull(userHome()) { "The system names no home directory" }.resolve(".cardstudio") }

@OptIn(ExperimentalForeignApi::class)
private fun environment(name: String): String? = getenv(name)?.toKString()?.takeIf { it.isNotBlank() }

/** What the gzip file [bytes] holds (RFC 1952), one member. */
private fun gunzip(bytes: ByteArray): ByteArray {
    require(bytes.size > GZIP_HEADER && bytes[0] == GZIP_1 && bytes[1] == GZIP_2) { "Not a gzip file" }
    val flags = bytes[FLAGS_AT].toInt()
    var at = GZIP_HEADER
    if (flags and EXTRA != 0) at += 2 + (bytes[at].toInt() and BYTE) + ((bytes[at + 1].toInt() and BYTE) shl Byte.SIZE_BITS)
    for (text in listOf(NAME, COMMENT)) if (flags and text != 0) while (bytes[at++] != 0.toByte()) Unit
    if (flags and HEADER_CHECKSUM != 0) at += 2
    return Deflate.decompress(bytes.copyOfRange(at, bytes.size - GZIP_END))
}

private const val DOWNLOAD_TIMEOUT_MS = 60_000
private const val GZIP_1 = 0x1f.toByte()
private const val GZIP_2 = 0x8b.toByte()
private const val GZIP_HEADER = 10
private const val GZIP_END = 8
private const val FLAGS_AT = 3
private const val HEADER_CHECKSUM = 2
private const val EXTRA = 4
private const val NAME = 8
private const val COMMENT = 16
private const val BYTE = 0xff
