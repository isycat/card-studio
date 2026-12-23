package com.isycat.cardstudio.eufymakeexport

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import com.isycat.cardstudio.plugin.ButtonPriority
import com.isycat.cardstudio.plugin.ExportHost
import com.isycat.cardstudio.plugin.ExportPage
import com.isycat.cardstudio.plugin.ExportTag
import com.isycat.cardstudio.plugin.Exporter
import com.isycat.cardstudio.plugin.Plugin
import com.isycat.eufymake.Bed
import com.isycat.eufymake.EufyMakeProject
import com.isycat.eufymake.LayerBuilder
import com.isycat.eufymake.PngImage
import com.isycat.eufymake.TextureLayer
import com.isycat.eufymake.eufyMakeProject
import com.isycat.eufymake.mm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.io.File

/** The eufyMake export plugin, named in `META-INF/services/com.isycat.cardstudio.plugin.Plugin`. */
class EufyMakeExportPlugin : Plugin {
    override val name = "eufyMake export"
    override val version = "1.0"
    override val exporters: List<Exporter> = listOf(EufyMakeExporter())
}

/**
 * Exports the sheets as an eufyMake Studio project, one per page: each tag a layer covering the whole page, bottom
 * first, placed on the E1's bed as [EufyMakeSettings] say. It asks for the settings first, remembers them when they
 * aren't the defaults, then opens the project in eufyMake. High priority, so it takes the export button.
 */
class EufyMakeExporter : Exporter {
    override val id = ID
    override val label = "Export to eufyMake"

    @Composable
    override fun Icon() = Icon(Icons.Outlined.Print, null)

    override val buttonPriority = ButtonPriority.HIGH

    override suspend fun export(host: ExportHost) {
        val pages = host.pages
        val first = pages.firstOrNull() ?: return
        val settingsFile = File(host.configDir, SETTINGS_FILE)
        val settings =
            host.dialog<EufyMakeSettings> { close ->
                ExportDialog(host.tags, first, EufyMakeSettings.load(settingsFile), close)
            } ?: return
        settings.save(settingsFile)
        val target = host.pickSaveFile(label, "${host.projectName}.empf", "eufyMake projects", "empf") ?: return
        val files = pages.map {
            if (pages.size ==
                1
            ) {
                target
            } else {
                File(target.parentFile, "${target.nameWithoutExtension}-page-${it.number}.empf")
            }
        }
        var outside = false
        pages.forEachIndexed { index, page ->
            fun progress(fraction: Double) = host.progress(((index + fraction) / pages.size).toFloat())
            val name = if (pages.size == 1) host.projectName else "${host.projectName} page ${page.number}"
            val project = EufyMakeExport.project(name, page, settings) { done, total -> progress(BUILD_SHARE * done / total) }
            outside = outside || project.layersOutsideBed.isNotEmpty()
            runInterruptible(Dispatchers.IO) {
                project.writeTo(files[index].toPath()) { progress(BUILD_SHARE + (1 - BUILD_SHARE) * it) }
            }
        }
        val written = if (files.size == 1) files.single().name else "${files.size} projects in ${target.parentFile.name}"
        val warning = if (outside) ", but the page sticks out of the bed: move it onto the bed in eufyMake" else ""
        host.showStatus("Exported $written for eufyMake$warning")
        host.open(files.first())
    }

    companion object {
        const val ID = "com.isycat.cardstudio.eufymake"
        const val SETTINGS_FILE = "settings.properties"

        // Rendering and encoding the sheets takes about as long as writing the project.
        private const val BUILD_SHARE = 0.6
    }
}

/** Builds eufyMake projects from cardSTUDIO's pages. */
object EufyMakeExport {
    /**
     * [page] as an eufyMake project called [name]: each of its sheets a layer, bottom first, rendered and encoded one at
     * a time so only one is ever held at full size. [onSheet] hears each one done, out of how many.
     */
    fun project(
        name: String,
        page: ExportPage,
        settings: EufyMakeSettings,
        onSheet: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): EufyMakeProject = eufyMakeProject(name) {
        print = settings.print
        fun LayerBuilder.onBed() {
            rotation = settings.rotation
            from(settings.corner, settings.xMm.mm, settings.yMm.mm)
            val (width, height) = footprint(page, settings)
            size(width.mm, height.mm)
        }
        page.sheets.forEachIndexed { index, sheet ->
            val png = PngImage.encode(sheet.image(), sheet.tag.name)
            if (sheet.tag.kind == ExportTag.Kind.DEPTH) {
                texture(png) {
                    onBed()
                    thickness = textureHeightMm(sheet.depthMm).mm
                    ink = settings.depthInk
                }
            } else {
                image(png) {
                    onBed()
                    ink = settings.inkFor(sheet.tag).ink
                }
            }
            onSheet(index + 1, page.sheets.size)
        }
    }

    /** The page's width and height on the bed, in mm, once it's turned. */
    fun footprint(page: ExportPage, settings: EufyMakeSettings): Pair<Double, Double> =
        if (settings.rotation.isSideways) page.heightMm to page.widthMm else page.widthMm to page.heightMm

    /** Whether the page, turned and placed as [settings] say, is all on the E1's bed. */
    fun fitsBed(page: ExportPage, settings: EufyMakeSettings): Boolean {
        val (width, height) = footprint(page, settings)
        return settings.xMm >= 0 && settings.yMm >= 0 && settings.xMm + width <= BED.width.millimetres + FIT_TOLERANCE_MM &&
            settings.yMm + height <= BED.height.millimetres + FIT_TOLERANCE_MM
    }

    /**
     * The texture height for a depth sheet whose white stands for [depthMm], within what eufyMake allows (0.3 to 2 mm);
     * the default 0.3 mm when the sheet doesn't say.
     */
    fun textureHeightMm(depthMm: Double?): Double = (depthMm ?: TextureLayer.MIN_THICKNESS.millimetres)
        .coerceIn(TextureLayer.MIN_THICKNESS.millimetres, TextureLayer.MAX_THICKNESS.millimetres)

    val BED: Bed = Bed.E1

    // A page that fits exactly isn't pushed out by rounding.
    private const val FIT_TOLERANCE_MM = 0.001
}
