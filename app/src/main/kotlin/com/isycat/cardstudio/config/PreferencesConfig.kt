package com.isycat.cardstudio.config

import com.isycat.cardstudio.core.Anchor
import com.isycat.cardstudio.core.AxisAnchor
import com.isycat.cardstudio.core.PageFrame
import com.isycat.cardstudio.core.Spacing
import com.isycat.cardstudio.core.SpacingMode
import java.io.File
import java.util.Properties

/**
 * Remembers the last page, spacing and anchor (the starting point for a new project) and last-used folders between
 * runs, in ~/.cardstudio/preferences.properties.
 */
class PreferencesConfig(private val file: File = ConfigUtils.preferencesFile) {
    private val props = Properties().apply { if (file.exists()) file.inputStream().use { load(it) } }

    var imageDir: File?
        get() = dir(IMAGE_DIR)
        set(value) = setOrRemove(IMAGE_DIR, value?.absolutePath)

    var exportDir: File?
        get() = dir(EXPORT_DIR)
        set(value) = setOrRemove(EXPORT_DIR, value?.absolutePath)

    var projectDir: File?
        get() = dir(PROJECT_DIR)
        set(value) = setOrRemove(PROJECT_DIR, value?.absolutePath)

    /** Where cards were last exported to as `.cscard` files. */
    var cardDir: File?
        get() = dir(CARD_DIR)
        set(value) = setOrRemove(CARD_DIR, value?.absolutePath)

    /** Projects opened or saved lately, newest first, leaving out any that have since gone. */
    val recentProjects: List<File>
        get() = props.getProperty(RECENT_PROJECTS).orEmpty().lines().filter { it.isNotBlank() }.map(::File).filter { it.isFile }

    /** Puts [project] at the top of [recentProjects]. */
    fun rememberProject(project: File) {
        val file = project.absoluteFile
        val list = (listOf(file) + recentProjects.filter { it.absoluteFile != file }).take(MAX_RECENT)
        setOrRemove(RECENT_PROJECTS, list.joinToString("\n") { it.path })
    }

    /** The plugins switched off in Settings, by file name, each with the name and version it last loaded with. */
    var disabledPlugins: Map<String, String>
        get() = props.getProperty(DISABLED_PLUGINS).orEmpty().lines().filter { it.isNotBlank() }.associate {
            it.substringBefore('\t') to it.substringAfter('\t')
        }
        set(value) = setOrRemove(DISABLED_PLUGINS, value.entries.joinToString("\n") { "${it.key}\t${it.value}" }.ifEmpty { null })

    /**
     * Whether cardSTUDIO offers to open its files on a double-click ([com.isycat.compose.ui.FileTypesOffer]); "Don't ask
     * again" turns it off, Settings back on. On until then.
     */
    var offerFileTypes: Boolean
        get() = props.getProperty(OFFER_FILE_TYPES) != "off"
        set(value) = setOrRemove(OFFER_FILE_TYPES, if (value) null else "off")

    /**
     * Export priorities the user changed in Settings, by exporter id. One left at its exporter's own isn't stored, so
     * nothing is written until one is changed.
     */
    var exportPriorities: Map<String, Double>
        get() = props.getProperty(EXPORT_PRIORITIES).orEmpty().lines().filter { it.isNotBlank() }.mapNotNull { line ->
            line.substringAfter('\t').toDoubleOrNull()?.takeIf { it.isFinite() }?.let { line.substringBefore('\t') to it }
        }.toMap()
        set(value) = setOrRemove(EXPORT_PRIORITIES, value.entries.joinToString("\n") { "${it.key}\t${it.value}" }.ifEmpty { null })

    /**
     * Shortcuts the user changed in Settings: by command id, the keys it has now (none, when they took them all away).
     * A command at its defaults isn't stored, so nothing is written until a shortcut is changed.
     */
    var shortcuts: Map<String, List<String>>
        get() = props.getProperty(SHORTCUTS).orEmpty().lines().filter { it.isNotBlank() }.associate { line ->
            line.substringBefore('\t') to line.substringAfter('\t', "").split(',').map { it.trim() }.filter { it.isNotEmpty() }
        }
        set(value) {
            val lines = value.entries.joinToString("\n") { (id, keys) -> "$id\t${keys.joinToString(", ")}" }
            setOrRemove(SHORTCUTS, lines.ifEmpty { null })
        }

    val frame: PageFrame
        get() {
            val width = props.getProperty(PAGE_WIDTH)?.toDoubleOrNull()?.takeIf { it > 0 }
            val height = props.getProperty(PAGE_HEIGHT)?.toDoubleOrNull()?.takeIf { it > 0 }
            if (width == null || height == null) return PageFrame.DEFAULT
            return PageFrame(props.getProperty(PAGE_NAME) ?: PageFrame.custom(width, height).name, width, height)
        }

    val spacing: Spacing
        get() {
            val x = props.getProperty(SPACING_X)?.toDoubleOrNull()?.takeIf { it.isFinite() }
            val y = props.getProperty(SPACING_Y)?.toDoubleOrNull()?.takeIf { it.isFinite() }
            val mode = props.getProperty(SPACING_MODE)?.let { runCatching { SpacingMode.valueOf(it) }.getOrNull() }
            return if (x == null || y == null || mode == null) Spacing.DEFAULT else Spacing(x, y, mode)
        }

    val anchor: Anchor
        get() {
            fun axis(key: String) = props.getProperty(key)?.let { runCatching { AxisAnchor.valueOf(it) }.getOrNull() } ?: AxisAnchor.CENTER
            return Anchor(axis(ANCHOR_X), axis(ANCHOR_Y))
        }

    fun rememberLayout(frame: PageFrame, spacing: Spacing, anchor: Anchor) {
        props.setProperty(PAGE_NAME, frame.name)
        props.setProperty(PAGE_WIDTH, frame.widthMm.toString())
        props.setProperty(PAGE_HEIGHT, frame.heightMm.toString())
        OLD_SPACING_KEYS.forEach(props::remove)
        props.setProperty(SPACING_X, spacing.xMm.toString())
        props.setProperty(SPACING_Y, spacing.yMm.toString())
        props.setProperty(SPACING_MODE, spacing.mode.name)
        props.setProperty(ANCHOR_X, anchor.horizontal.name)
        props.setProperty(ANCHOR_Y, anchor.vertical.name)
        save()
    }

    private fun dir(key: String): File? = props.getProperty(key)?.let(::File)?.takeIf { it.isDirectory }

    /** Sets or removes [key], writing the file only when that changes it. */
    private fun setOrRemove(key: String, value: String?) {
        if (props.getProperty(key) == value) return
        if (value == null) props.remove(key) else props.setProperty(key, value)
        save()
    }

    private fun save() {
        file.parentFile?.mkdirs()
        file.outputStream().use { props.store(it, "cardSTUDIO preferences") }
    }

    private companion object {
        const val PAGE_NAME = "page.name"
        const val PAGE_WIDTH = "page.widthMm"
        const val PAGE_HEIGHT = "page.heightMm"

        // Before 2026-10-20 a period was stored as the gap before each card; those values would now mean a pitch, so the
        // old keys are dropped rather than read.
        val OLD_SPACING_KEYS = listOf("spacing.mm", "spacing.xMm", "spacing.yMm", "spacing.mode")
        const val SPACING_X = "layout.spacing.xMm"
        const val SPACING_Y = "layout.spacing.yMm"
        const val SPACING_MODE = "layout.spacing.mode"
        const val ANCHOR_X = "layout.anchor.horizontal"
        const val ANCHOR_Y = "layout.anchor.vertical"
        const val IMAGE_DIR = "dir.images"
        const val EXPORT_DIR = "dir.export"
        const val PROJECT_DIR = "dir.projects"
        const val CARD_DIR = "dir.cards"
        const val RECENT_PROJECTS = "projects.recent"
        const val MAX_RECENT = 8
        const val DISABLED_PLUGINS = "plugins.disabled"
        const val EXPORT_PRIORITIES = "export.priorities"
        const val SHORTCUTS = "shortcuts"
        const val OFFER_FILE_TYPES = "fileTypes.offer"
    }
}
