package com.isycat.cardstudio.io

import com.isycat.cardstudio.CardLayer
import com.isycat.cardstudio.Measure
import com.isycat.cardstudio.Project
import com.isycat.cardstudio.core.CardEntry
import com.isycat.cardstudio.core.CardSize
import com.isycat.cardstudio.core.Fill
import com.isycat.cardstudio.core.FillEntry
import com.isycat.cardstudio.core.ImageLoader
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerEntry
import com.isycat.cardstudio.core.LayerExporter
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.LayerSettings
import com.isycat.cardstudio.core.LayerTag
import com.isycat.cardstudio.core.PageEntry
import com.isycat.cardstudio.core.PageFrame
import com.isycat.cardstudio.core.ProjectCodec
import com.isycat.cardstudio.core.ProjectFile
import com.isycat.cardstudio.core.Spacing
import com.isycat.cardstudio.core.SpacingEntry
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.IdentityHashMap

/** A project read from disk, with the images that couldn't be loaded (they keep their slot as blank stand-ins). */
data class OpenedProject(val project: Project, val failures: List<String>)

/**
 * Reads and writes `.cshproj` files: YAML that points at the card images rather than holding them. Older `.chproj` files
 * open the same way, and are saved again as `.cshproj`.
 */
object ProjectIo {
    /** Whether [file] is a project: a `.cshproj`, or an older `.chproj`. */
    fun isProject(file: File): Boolean = file.extension.lowercase() in ProjectFile.EXTENSIONS

    /** Whether Save can write a project opened from [file] straight back to it: not when it's an older `.chproj`. */
    fun savesInPlace(file: File): Boolean = file.extension.equals(ProjectFile.EXTENSION, ignoreCase = true)

    /** The name a project opened from [file] is offered to be saved as: its own, as a `.cshproj`. */
    fun saveName(file: File): String = "${file.nameWithoutExtension}.${ProjectFile.EXTENSION}"

    /**
     * The folder beside [projectFile] that images without a file of their own (pasted, downloaded, or from a card file)
     * are saved into, e.g. `deck-images` for `deck.cshproj`.
     */
    fun pastedDir(projectFile: File): File = File(projectFile.absoluteFile.parentFile, "${projectFile.nameWithoutExtension}-images")

    /**
     * Writes [project] to [file]. Images with no file holding them ([LayerImage.stored]) are saved as PNGs in
     * [pastedDir] first; the returned map says what each of those images became.
     */
    fun write(project: Project, file: File): Map<LayerImage, LayerImage> {
        val dir = file.absoluteFile.parentFile
        val pasted = saveCopies(project, file)
        val entry =
            ProjectFile(
                version = ProjectFile.CURRENT_VERSION,
                page =
                PageEntry(
                    project.frame.name,
                    project.frame.widthMm,
                    project.frame.heightMm,
                    project.formulas[Measure.PAGE_WIDTH],
                    project.formulas[Measure.PAGE_HEIGHT],
                ),
                spacing =
                SpacingEntry(
                    project.spacing.xMm,
                    project.spacing.yMm,
                    project.spacing.mode,
                    project.formulas[Measure.SPACING_X],
                    project.formulas[Measure.SPACING_Y],
                ),
                anchor = project.anchor,
                fill = project.fill?.let { FillEntry(it.marginMm, project.formulas[Measure.FILL_MARGIN]) },
                customTags = project.customTags.map { it.name },
                layerOrder = project.layerOrder,
                tagSettings = project.tagSettings.mapNotNull { (tag, settings) -> settings.orNull()?.let { tag.name to it } }.toMap(),
                cards =
                project.cards.mapIndexed { index, layers ->
                    val forced = project.cardSizes.getOrNull(index)
                    CardEntry(
                        layers.map { layer ->
                            val image = pasted[layer.image] ?: layer.image
                            val stored = checkNotNull(image.stored)
                            val source = image.source
                            LayerEntry(
                                layer.tag.name,
                                ProjectCodec.pathFor(stored, dir),
                                image.size.widthPx,
                                image.size.heightPx,
                                layer.tagSetByUser,
                                source = (source as? ImageSource.FromFile)?.file?.takeIf {
                                    it != stored
                                }?.let { ProjectCodec.pathFor(it, dir) },
                                url = (source as? ImageSource.FromWeb)?.url,
                                settings = layer.settings.orNull(),
                            )
                        },
                        forced?.widthPx,
                        forced?.heightPx,
                    )
                },
            )
        writeAtomically(file, ProjectCodec.encode(entry))
        return pasted
    }

    /**
     * Reads [file] and loads every image it points at. A file that's used by several cards is loaded once. A copy saved
     * beside the project gets back the source it was a copy of, to reload from.
     */
    fun read(file: File, load: (File) -> LayerImage = ImageLoader::load): OpenedProject {
        val entry = ProjectCodec.decode(file.readText())
        val dir = file.absoluteFile.parentFile
        val failures = mutableListOf<String>()
        val loaded = mutableMapOf<Triple<File, String?, String?>, LayerImage>()
        val customTags = entry.customTags.map(::LayerTag).toMutableList()
        fun tagFor(name: String): LayerTag =
            (LayerTag.BUILT_IN + customTags).firstOrNull { it.sameAs(name) } ?: LayerTag(name.trim()).also { customTags += it }

        val cards =
            entry.cards.map { card ->
                card.layers.map { layer ->
                    val image = ProjectCodec.fileFor(layer.file, dir)
                    val loadedImage = loaded.getOrPut(Triple(image, layer.source, layer.url)) {
                        loadLayer(layer, image, dir, load, failures)
                    }
                    CardLayer(loadedImage, tagFor(layer.tag), layer.tagSetByUser, layer.settings ?: LayerSettings.NONE)
                }
            }
        val frame = PageFrame(entry.page.name, entry.page.widthMm, entry.page.heightMm)
        val spacing = Spacing(entry.spacing.xMm, entry.spacing.yMm, entry.spacing.mode)
        val formulas =
            listOfNotNull(
                entry.page.widthFormula?.let { Measure.PAGE_WIDTH to it },
                entry.page.heightFormula?.let { Measure.PAGE_HEIGHT to it },
                entry.spacing.xFormula?.let { Measure.SPACING_X to it },
                entry.spacing.yFormula?.let { Measure.SPACING_Y to it },
                entry.fill?.marginFormula?.let { Measure.FILL_MARGIN to it },
            ).toMap()
        val cardSizes = entry.cards.map { card -> card.widthPx?.let { width -> card.heightPx?.let { CardSize(width, it) } } }
        val fill = entry.fill?.let { Fill(it.marginMm) }
        val tagSettings = entry.tagSettings.entries.associate { (name, settings) -> tagFor(name) to settings }.filterValues { !it.isEmpty }
        return OpenedProject(
            Project(frame, spacing, entry.anchor, customTags.toList(), cards, formulas, cardSizes, fill, entry.layerOrder, tagSettings),
            failures,
        )
    }

    /** Loads [layer]'s [image], or a stand-in for it when it can't be read, with the source it's a copy of, if it is one. */
    private fun loadLayer(
        layer: LayerEntry,
        image: File,
        dir: File,
        load: (File) -> LayerImage,
        failures: MutableList<String>,
    ): LayerImage {
        val read =
            runCatching { load(image) }.getOrElse {
                failures += "${image.name}: ${it.message ?: "couldn't be read"}"
                ImageLoader.missing(image, CardSize(layer.widthPx, layer.heightPx))
            }
        val source = layer.url?.let(ImageSource::FromWeb) ?: layer.source?.let { ImageSource.FromFile(ProjectCodec.fileFor(it, dir)) }
        return if (source == null) read else read.copy(source = source, stored = image)
    }

    private fun saveCopies(project: Project, file: File): Map<LayerImage, LayerImage> {
        // Keyed by identity: a duplicated card shares its image with the original, and both get the same file.
        val saved = IdentityHashMap<LayerImage, LayerImage>()
        val dir = pastedDir(file)
        project.cards.flatten().map { it.image }.filter { it.stored == null }.forEach { image ->
            if (saved.containsKey(image)) return@forEach
            dir.mkdirs()
            val stem = if (image.source is ImageSource.Pasted) "pasted" else fileSafe(image.source.label.substringBeforeLast('.'), "image")
            val target = generateSequence(1) { it + 1 }.map { File(dir, "$stem-$it.png") }.first { !it.exists() }
            LayerExporter.writePng(image.image, target)
            // A pasted image has nowhere else to come from, so its copy becomes its source, to edit and reload.
            val source = if (image.source is ImageSource.Pasted) ImageSource.FromFile(target) else image.source
            saved[image] = image.copy(source = source, stored = target)
        }
        return saved
    }

    /** Writes [text] to [file] in one go: a crash part way through leaves the old file, not half of the new one. */
    internal fun writeAtomically(file: File, text: String) {
        val temp = File(file.absoluteFile.parentFile, ".${file.name}.tmp")
        temp.writeText(text)
        try {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}

private val UNSAFE_IN_NAMES = Regex("""[\\/:*?"<>|\p{Cntrl}]+""")

/** [name] with the characters file names can't have on some platform made spaces, or [fallback] if nothing's left. */
internal fun fileSafe(name: String, fallback: String): String = name.replace(UNSAFE_IN_NAMES, " ").trim().ifEmpty { fallback }
