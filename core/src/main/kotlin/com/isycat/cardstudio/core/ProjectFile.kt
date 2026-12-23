package com.isycat.cardstudio.core

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.charleskorn.kaml.YamlMap
import com.charleskorn.kaml.YamlScalar
import kotlinx.serialization.Serializable
import java.io.File

/**
 * A saved project (`.cshproj`), written as YAML of these classes. [version] says which shape the file has: bump
 * [CURRENT_VERSION] whenever the shape changes, and teach [ProjectCodec.decode] to read the older ones.
 */
@Serializable
data class ProjectFile(
    val version: Int,
    val page: PageEntry,
    val spacing: SpacingEntry,
    /** Where the block of cards sits on the page. */
    val anchor: Anchor = Anchor.DEFAULT,
    /** Filling the gaps between and around cards; left out when it's off. */
    val fill: FillEntry? = null,
    /** Tags the user made, in the order they were made. The built-in tags always exist, so they aren't listed. */
    val customTags: List<String> = emptyList(),
    /**
     * Every tag by name in the order the layers stack and export, bottom first; left out while it's the built-in tags
     * then the custom ones. A tag missing from it goes after the ones in it.
     */
    val layerOrder: List<String> = emptyList(),
    /** How each tag's layers are processed on every card, by tag name, where a card's layer doesn't say otherwise. */
    val tagSettings: Map<String, LayerSettings> = emptyMap(),
    val cards: List<CardEntry> = emptyList(),
) {
    companion object {
        const val CURRENT_VERSION = 1
        const val EXTENSION = "cshproj"

        /** What project files were called before 2026-10-23; they still open, and are saved again as [EXTENSION]. */
        const val OLD_EXTENSION = "chproj"

        /** Every extension a project opens from. */
        val EXTENSIONS = listOf(EXTENSION, OLD_EXTENSION)
    }
}

/** The page. A size typed as a sum (`63.5+4`) keeps the sum in its formula, so its parts can be changed later. */
@Serializable
data class PageEntry(
    val name: String,
    val widthMm: Double,
    val heightMm: Double,
    val widthFormula: String? = null,
    val heightFormula: String? = null,
)

/** The spacing, with the sums it was typed as, like [PageEntry]. */
@Serializable
data class SpacingEntry(
    val xMm: Double,
    val yMm: Double,
    val mode: SpacingMode,
    val xFormula: String? = null,
    val yFormula: String? = null,
)

/** [Fill]'s settings, with the sum its margin was typed as, like [PageEntry]. */
@Serializable
data class FillEntry(val marginMm: Double, val marginFormula: String? = null)

/** A card's images in the order the card lists them, and the size it's forced to print at, when it is. */
@Serializable
data class CardEntry(val layers: List<LayerEntry>, val widthPx: Int? = null, val heightPx: Int? = null)

/**
 * One image of a card. [file] is relative to the project's folder when it can be, with `/` separators. The size is
 * kept so a file that has gone missing still holds its slot until it's back and reloaded. When [file] is a copy saved
 * beside the project, [source] or [url] says where the image came from, to reload it from there.
 */
@Serializable
data class LayerEntry(
    val tag: String,
    val file: String,
    val widthPx: Int,
    val heightPx: Int,
    val tagSetByUser: Boolean = false,
    /** The file the image came from, stored like [file], when [file] is a copy of it (it came in a card file). */
    val source: String? = null,
    /** The web address the image was downloaded from. */
    val url: String? = null,
    /** How the image is processed, where it differs from its tag's [ProjectFile.tagSettings]; left out when it doesn't. */
    val settings: LayerSettings? = null,
)

object ProjectCodec {
    private val yaml = Yaml(configuration = YamlConfiguration(encodeDefaults = false, strictMode = false))

    fun encode(project: ProjectFile): String = yaml.encodeToString(ProjectFile.serializer(), project)

    fun decode(text: String): ProjectFile {
        // Check the version before the shape, so a file from a newer app fails with a clear message, not a parse error.
        val version = ((yaml.parseToYamlNode(text) as? YamlMap)?.get<YamlScalar>("version"))?.toInt()
        requireNotNull(version) { "Not a cardSTUDIO project: it has no version" }
        require(version <= ProjectFile.CURRENT_VERSION) {
            "This project was saved by a newer cardSTUDIO (format $version); update the app to open it"
        }
        return yaml.decodeFromString(ProjectFile.serializer(), text)
    }

    /**
     * [file] as the project stores it: relative to [projectDir] when it's inside that folder, so the folder can move
     * as a whole, and absolute otherwise.
     */
    fun pathFor(file: File, projectDir: File): String {
        val absolute = file.absoluteFile.normalize()
        val dir = projectDir.absoluteFile.normalize()
        return (if (absolute.startsWith(dir)) absolute.relativeTo(dir) else absolute).invariantSeparatorsPath
    }

    /** The file a stored [path] points at, reading relative paths from [projectDir]. */
    fun fileFor(path: String, projectDir: File): File = File(path).let { if (it.isAbsolute) it else File(projectDir, path).normalize() }
}
