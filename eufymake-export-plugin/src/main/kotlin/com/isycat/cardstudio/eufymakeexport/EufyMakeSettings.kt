package com.isycat.cardstudio.eufymakeexport

import com.isycat.cardstudio.plugin.ExportTag
import com.isycat.eufymake.Corner
import com.isycat.eufymake.Ink
import com.isycat.eufymake.Material
import com.isycat.eufymake.PrintOrder
import com.isycat.eufymake.PrintQuality
import com.isycat.eufymake.PrintSettings
import com.isycat.eufymake.Rotation
import com.isycat.eufymake.TextureInk
import java.io.File
import java.util.Properties

/**
 * How the eufyMake export writes a project: the print settings, where each page goes on the bed and how it's turned,
 * and the ink each tag prints in. The defaults are isycat's: plastic, high quality, printed in sequence, each page
 * landscape from the bed's bottom-right corner, depth raised in gloss.
 */
data class EufyMakeSettings(
    val material: Material = Material.PLASTIC,
    val quality: PrintQuality = PrintQuality.HIGH,
    val order: PrintOrder = PrintOrder.SEQUENTIAL,
    val rotation: Rotation = Rotation.ANTICLOCKWISE,
    val corner: Corner = Corner.BOTTOM_RIGHT,
    /** How far the page is from [corner], across and up or down, in mm. */
    val xMm: Double = 0.0,
    val yMm: Double = 0.0,
    val depthInk: TextureInk = TextureInk.GLOSS,
    /** The ink of each tag that doesn't print in its default ([InkMode.defaultFor]), by its name in lower case. */
    val inks: Map<String, InkMode> = emptyMap(),
) {
    val print: PrintSettings get() = PrintSettings(material, quality, order)

    fun inkFor(tag: ExportTag): InkMode = inks[tag.name.lowercase()] ?: InkMode.defaultFor(tag)

    /** These settings with [tag] printing in [mode], leaving the tag out when that's its default. */
    fun withInk(tag: ExportTag, mode: InkMode): EufyMakeSettings {
        val key = tag.name.lowercase()
        return copy(inks = if (mode == InkMode.defaultFor(tag)) inks - key else inks + (key to mode))
    }

    /**
     * Saves these settings in [file], or, when they're all at their defaults, makes sure there's no file: nothing is
     * written for settings nobody changed.
     */
    fun save(file: File) {
        if (this == DEFAULT) {
            file.delete()
            return
        }
        val properties = Properties()
        fun put(key: String, value: Any, default: Any) {
            if (value != default) properties.setProperty(key, value.toString())
        }
        put(MATERIAL, material, DEFAULT.material)
        put(QUALITY, quality, DEFAULT.quality)
        put(ORDER, order, DEFAULT.order)
        put(ROTATION, rotation, DEFAULT.rotation)
        put(CORNER, corner, DEFAULT.corner)
        put(X, xMm, DEFAULT.xMm)
        put(Y, yMm, DEFAULT.yMm)
        put(DEPTH_INK, depthInk, DEFAULT.depthInk)
        inks.forEach { (tag, mode) -> properties.setProperty(INK_PREFIX + tag, mode.name) }
        file.parentFile?.mkdirs()
        file.bufferedWriter().use { properties.store(it, "cardSTUDIO's eufyMake export; only what isn't at its default") }
    }

    companion object {
        val DEFAULT = EufyMakeSettings()

        private const val MATERIAL = "material"
        private const val QUALITY = "quality"
        private const val ORDER = "printOrder"
        private const val ROTATION = "rotation"
        private const val CORNER = "corner"
        private const val X = "x"
        private const val Y = "y"
        private const val DEPTH_INK = "depthInk"
        private const val INK_PREFIX = "ink."

        /** The settings saved in [file], with defaults for anything it doesn't say (or can't be read). */
        fun load(file: File): EufyMakeSettings {
            if (!file.isFile) return DEFAULT
            val properties = Properties()
            runCatching { file.bufferedReader().use(properties::load) }.onFailure { return DEFAULT }
            fun text(key: String) = properties.getProperty(key)?.trim()
            fun number(key: String, default: Double) = text(key)?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: default
            return EufyMakeSettings(
                material = enumOf(text(MATERIAL), DEFAULT.material),
                quality = enumOf(text(QUALITY), DEFAULT.quality),
                order = enumOf(text(ORDER), DEFAULT.order),
                rotation = enumOf(text(ROTATION), DEFAULT.rotation),
                corner = enumOf(text(CORNER), DEFAULT.corner),
                xMm = number(X, DEFAULT.xMm),
                yMm = number(Y, DEFAULT.yMm),
                depthInk = enumOf(text(DEPTH_INK), DEFAULT.depthInk),
                inks =
                properties.stringPropertyNames()
                    .filter { it.startsWith(INK_PREFIX) }
                    .mapNotNull { key ->
                        InkMode.entries.firstOrNull { it.name == text(key) }?.let { key.removePrefix(INK_PREFIX) to it }
                    }.toMap(),
            )
        }

        private inline fun <reified E : Enum<E>> enumOf(name: String?, default: E): E =
            enumValues<E>().firstOrNull { it.name == name } ?: default
    }
}

/** The ink modes eufyMake offers an image layer, named as its "Ink mode" menu names them, with one pass of each ink. */
enum class InkMode(val label: String, val ink: Ink) {
    CMYK("CMYK", Ink.Cmyk()),
    WHITE("White", Ink.White()),
    GLOSS("Gloss", Ink.Gloss()),
    WHITE_CMYK("White + CMYK", Ink.WhiteCmyk()),
    CMYK_WHITE("CMYK + White", Ink.CmykWhite()),
    CMYK_WHITE_CMYK("CMYK + White + CMYK", Ink.CmykWhiteCmyk()),
    CMYK_GLOSS("CMYK + Gloss", Ink.CmykGloss()),
    WHITE_CMYK_GLOSS("White + CMYK + Gloss", Ink.WhiteCmykGloss()),
    ;

    companion object {
        /** White ink for the White tag; colour for everything else. */
        fun defaultFor(tag: ExportTag): InkMode = if (tag.kind == ExportTag.Kind.WHITE) WHITE else CMYK
    }
}
