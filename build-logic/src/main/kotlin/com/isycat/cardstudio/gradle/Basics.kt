package com.isycat.cardstudio.gradle

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.TreeMap
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** A plugin's `basics.txt`, as the kit's Basics reads it: the bundle's hash (null before the first), and its folders. */
internal class BasicsPin(file: File) {
    private val lines = file.readLines().map { it.trim() }
    val sha256: String? = lines.firstOrNull { it.startsWith(SHA256) }?.removePrefix(SHA256)
    val folders: List<String> = lines.filter { it.startsWith(FOLDER) }.map { it.removePrefix(FOLDER) }

    companion object {
        const val SHA256 = "sha256 "
        const val FOLDER = "folder "
    }
}

/** What packing and unpacking a plugin's basics bundle (the kit's Basics) have in common. */
@DisableCachingByDefault(because = "Run by hand, to change the bundle")
abstract class BasicsTask : DefaultTask() {
    /** The plugin's `basics.txt`. */
    @get:Internal
    abstract val pin: RegularFileProperty

    /** The folder the kit keeps bundles in, which card-studio-web's deployPacks uploads them from. */
    @get:Internal
    abstract val store: DirectoryProperty

    /** The bundle's files, unpacked, under the paths the plugin reads them by (`ptcg/fonts/GillSans.ttf`). */
    @get:Internal
    abstract val unpacked: DirectoryProperty

    protected fun bundle(sha256: String): File = store.get().asFile.resolve("$sha256.bundle")
}

/** Writes the files of the bundle that [pin] names into [unpacked], in place of what's there. */
@DisableCachingByDefault(because = "Run by hand, to change the bundle")
abstract class UnpackBasics : BasicsTask() {
    @TaskAction
    fun unpack() {
        val bundle = bundle(checkNotNull(BasicsPin(pin.get().asFile).sha256) { "basics.txt names no bundle yet" })
        check(bundle.isFile) { "The bundle isn't on this computer ($bundle): open the plugin once, which downloads it" }
        val into = unpacked.get().asFile.apply { deleteRecursively() }
        TarArchiveInputStream(GZIPInputStream(bundle.inputStream())).use { tar ->
            generateSequence { tar.nextEntry }.forEach { entry ->
                val file = into.resolve(entry.name)
                check(file.canonicalFile.startsWith(into.canonicalFile)) { "${entry.name} is outside the bundle" }
                file.parentFile.mkdirs()
                file.writeBytes(tar.readBytes())
            }
        }
        logger.lifecycle("Unpacked into $into")
    }
}

/** Makes a new bundle of the files in [unpacked], and names it in [pin]. The same files always make the same bundle. */
@DisableCachingByDefault(because = "Run by hand, to change the bundle")
abstract class PackBasics : BasicsTask() {
    @TaskAction
    fun pack() {
        val pinFile = pin.get().asFile
        val folders = BasicsPin(pinFile).folders
        val root = unpacked.get().asFile
        val files = TreeMap<String, File>()
        root.walkTopDown().filter { it.isFile }.associateByTo(files) { it.relativeTo(root).invariantSeparatorsPath }
        check(files.isNotEmpty()) { "There's nothing in $root: run unpackBasics first" }
        val strays = files.keys.filter { path -> folders.none(path::startsWith) }
        check(strays.isEmpty()) { "${pinFile.name} lists no folder for $strays" }

        val bytes = packed(files)
        val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val bundle = bundle(sha256)
        bundle.parentFile.mkdirs()
        bundle.writeBytes(bytes)
        val kept = pinFile.readLines().filterNot { it.startsWith(BasicsPin.SHA256) }
        pinFile.writeText((kept + "${BasicsPin.SHA256}$sha256").joinToString("\n", postfix = "\n"))
        logger.lifecycle("${files.size} files, ${bytes.size / KB} KB: $bundle")
    }

    // A plain tar: the kit's reader knows no extensions. Its entries have no date or owner, so equal files are equal bundles.
    private fun packed(files: Map<String, File>): ByteArray {
        val out = ByteArrayOutputStream()
        TarArchiveOutputStream(GZIPOutputStream(out)).use { tar ->
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_ERROR)
            for ((path, file) in files) {
                val bytes = file.readBytes()
                val entry = TarArchiveEntry(path).apply {
                    size = bytes.size.toLong()
                    setModTime(0L)
                }
                tar.putArchiveEntry(entry)
                tar.write(bytes)
                tar.closeArchiveEntry()
            }
        }
        return out.toByteArray()
    }

    private companion object {
        const val KB = 1024
    }
}

/** Writes the Kotlin constant `BASICS`, the kit's Basics that [pin] describes: native programs have no resources to read it from. */
@DisableCachingByDefault(because = "It writes a few lines")
abstract class BasicsSource : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val pin: RegularFileProperty

    /** The package the constant is in. */
    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val sources: DirectoryProperty

    @TaskAction
    fun write() {
        val basics = BasicsPin(pin.get().asFile)
        val folders = basics.folders.joinToString(", ") { "\"$it\"" }
        val file = sources.get().file(packageName.get().replace('.', '/') + "/PluginBasics.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            package ${packageName.get()}

            import com.isycat.cardstudio.kit.io.Basics

            /** The bundle that basics.txt names. */
            internal val BASICS = Basics("${checkNotNull(basics.sha256) { "basics.txt names no bundle yet" }}", listOf($folders))

            """.trimIndent(),
        )
    }
}

/**
 * Fails when a plugin's resources hold a file that belongs in its basics bundle, which is kept out of the repository:
 * one in a folder its [pin] lists, or a font anywhere.
 */
@DisableCachingByDefault(because = "It only reads file names")
abstract class CheckBasics : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val pin: RegularFileProperty

    /** The modules' resource folders. */
    @get:Internal
    abstract val resources: ConfigurableFileCollection

    /** Every file in them, so the check runs again when one is added. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val files: ConfigurableFileCollection

    /** The root project's name, for the message. */
    @get:Input
    abstract val plugin: Property<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val folders = BasicsPin(pin.get().asFile).folders
        val found =
            resources.files.filter { it.isDirectory }.flatMap { root ->
                root.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath }.toList()
            }.filter { path ->
                (folders.any(path::startsWith) && !path.endsWith("/basics.txt")) || path.substringAfterLast('.').lowercase() in FONTS }.sorted()
        check(found.isEmpty()) {
            "${plugin.get()} has files that belong in its basics bundle, not in the repository (packBasics): $found"
        }
        report.get().asFile.writeText("ok\n")
    }

    private companion object {
        val FONTS = setOf("ttf", "otf", "ttc", "woff", "woff2")
    }
}
