package com.isycat.cardstudio.gradle

import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

/**
 * Merges jars into one without unpacking them: each entry's compressed bytes are copied as they are, in classpath order,
 * and where two jars have the same path the first one's wins. The first jar is the plugin's own and goes in whole, its
 * manifest too; the libraries after it leave out what [excludes] names. A Jar task over zipTree() would unpack and
 * recompress every file of every library on each build.
 */
abstract class MergeJars : DefaultTask() {
    /** The jars, in classpath order: the plugin's own first. */
    @get:Classpath
    abstract val jars: ConfigurableFileCollection

    /** What the libraries leave out, as Ant-style paths: `*` within a folder, `**` across folders. */
    @get:Input
    abstract val excludes: ListProperty<String>

    @get:OutputFile
    abstract val archiveFile: RegularFileProperty

    @TaskAction
    fun merge() {
        val leftOut = excludes.get().map(::antPattern)
        val seen = HashSet<String>()
        ZipArchiveOutputStream(archiveFile.get().asFile).use { out ->
            jars.files.filter { it.isFile }.forEachIndexed { index, jar ->
                @Suppress("DEPRECATION") // ZipFile.builder() is newer than some commons-compress another plugin may bring
                ZipFile(jar).use { zip ->
                    for (entry in zip.entriesInPhysicalOrder) {
                        val path = entry.name.removeSuffix("/")
                        if (index > 0 && leftOut.any { it.matches(path) }) continue
                        if (seen.add(entry.name)) out.addRawArchiveEntry(entry, zip.getRawInputStream(entry))
                    }
                }
            }
        }
    }

    private companion object {
        /** An Ant-style path as a regex: `**` any number of folders (none too), `*` and `?` within one. */
        fun antPattern(pattern: String): Regex {
            val regex = StringBuilder()
            var i = 0
            while (i < pattern.length) {
                when {
                    pattern.startsWith("/**", i) -> regex.append("(/.*)?").also { i += 3 }
                    pattern.startsWith("**/", i) -> regex.append("(.*/)?").also { i += 3 }
                    pattern.startsWith("**", i) -> regex.append(".*").also { i += 2 }
                    pattern[i] == '*' -> regex.append("[^/]*").also { i++ }
                    pattern[i] == '?' -> regex.append("[^/]").also { i++ }
                    else -> regex.append(Regex.escape(pattern[i].toString())).also { i++ }
                }
            }
            return Regex(regex.toString())
        }
    }
}
