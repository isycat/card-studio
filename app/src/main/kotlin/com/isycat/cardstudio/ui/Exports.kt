package com.isycat.cardstudio.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.config.ConfigUtils
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerExporter
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.LayerTag
import com.isycat.cardstudio.core.Layout
import com.isycat.cardstudio.core.Print
import com.isycat.cardstudio.core.Units
import com.isycat.cardstudio.core.areas
import com.isycat.cardstudio.io.CardIo
import com.isycat.cardstudio.io.Dialogs
import com.isycat.cardstudio.plugin.ButtonPriority
import com.isycat.cardstudio.plugin.ExportCard
import com.isycat.cardstudio.plugin.ExportHost
import com.isycat.cardstudio.plugin.ExportLayer
import com.isycat.cardstudio.plugin.ExportPage
import com.isycat.cardstudio.plugin.ExportSheet
import com.isycat.cardstudio.plugin.ExportTag
import com.isycat.cardstudio.plugin.Exporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.io.File

/**
 * The app's own export, one full-resolution PNG per tag into a folder: of every tag the cards use, or of [only], in the
 * project in front ([project]) as the export starts. It's an [Exporter] like a plugin's, at [ButtonPriority.NORMAL].
 * [onSheet] hears each sheet written, out of how many.
 */
class PngExport(
    private val project: () -> AppState,
    private val dialogs: Dialogs,
    private val only: LayerTag? = null,
    private val onSheet: (done: Int, total: Int) -> Unit = { _, _ -> },
) : Exporter {
    override val id: String = ID

    override val label: String
        get() {
            val tags = project().usedTags
            return when {
                only != null -> "Export ${only.name} only"
                tags.isEmpty() -> "Export layers as PNGs"
                else -> "Export ${tags.size.plural("layer")}"
            }
        }

    @Composable
    override fun Icon() = Icon(Icons.Default.SaveAlt, null)

    override val buttonPriority: Double = ButtonPriority.NORMAL

    override suspend fun export(host: ExportHost) {
        val state = project()
        val tags = only?.let(::listOf) ?: state.usedTags
        val dir = dialogs.pickExportDir() ?: return
        val files = state.export(dir, tags, onSheet)
        host.showStatus("Exported ${files.size.plural("PNG")} to ${dir.absolutePath}")
    }

    companion object {
        const val ID = "com.isycat.cardstudio.png"
    }
}

/**
 * The open project as an [Exporter] sees it, taken when the export starts so edits made meanwhile don't reach it. The
 * images render when asked for, on the exporter's thread. [actions] shows its dialogs and progress.
 */
class AppExportHost(
    state: AppState,
    private val dialogs: Dialogs,
    private val actions: Actions,
    private val scope: CoroutineScope,
    private val exporterId: String,
) : ExportHost {
    private val status: (String) -> Unit = { message -> scope.launch { state.status = message } }

    override val projectName: String = state.projectName
    override val projectFile: File? = state.projectFile
    override val pxPerMm: Double = Units.PX_PER_MM

    private val tagsByName = state.usedTags.associateWith { ExportTag(it.name, kindOf(it)) }
    override val tags: List<ExportTag> = tagsByName.values.toList()

    // Taken now, checked when the pages are first asked for: the app's own export of one tag doesn't need them all.
    private val layout = runCatching { state.exportLayout(state.usedTags) }
    private val cards = state.cards
    private val fill = state.fill
    private val tagSettings = state.tagSettings
    private val tallest = state.tallestDepthMm
    private val sheets = tagsByName.keys.associateWith { state.sheetLayer(it) }

    override val pages: List<ExportPage> by lazy { pagesOf(layout.getOrThrow()) }

    override val configDir: File get() = ConfigUtils.getConfigFile("plugins/${File(exporterId).name}").apply { mkdirs() }

    override suspend fun <T : Any> dialog(content: @Composable (close: (T?) -> Unit) -> Unit): T? = actions.showDialog(content)

    override suspend fun pickSaveFile(title: String, fileName: String, typeName: String, extension: String): File? =
        dialogs.pickExportFile(title, fileName, typeName, extension)

    override fun progress(fraction: Float) {
        scope.launch { actions.showExportProgress(fraction.coerceIn(0f, 1f)) }
    }

    override fun showStatus(message: String) = status(message)

    override fun open(file: File) {
        scope.launch(Dispatchers.IO) {
            runCatching { Desktop.getDesktop().open(file) }.onFailure { status("Couldn't open ${file.name}: ${it.message}") }
        }
    }

    private fun pagesOf(layout: Layout): List<ExportPage> {
        val sheetCards = cards.map { it.sheetCard }
        return (0 until layout.pageCount).map { page ->
            val pageSheets =
                tagsByName.map { (tag, exported) ->
                    val prints = checkNotNull(sheets[tag]).prints
                    ExportSheet(exported, tallest.takeIf { tag == LayerTag.DEPTH }) {
                        LayerExporter.render(layout, prints, page, tag.name, sheetCards, fill)
                    }
                }
            val onPage =
                layout.areas(sheetCards, page, fill).map { area ->
                    val card = cards[area.cardIndex]
                    val sheetCard = checkNotNull(sheetCards[area.cardIndex])
                    val bleed = area.bleed
                    // Each layer's own depth stands for itself here, so it isn't darkened against the tallest.
                    val layers =
                        card.layers.mapNotNull { layer ->
                            val exported = tagsByName[layer.tag] ?: return@mapNotNull null
                            val applied = layer.applied(tagSettings)
                            val print = Print(layer.image.image, applied.processing(layer.tag, tallestDepthMm = null))
                            ExportLayer(exported, layer.image.sourceOrNull, applied.depthMm.takeIf { layer.tag == LayerTag.DEPTH }) {
                                LayerExporter.renderCard(layout, area, print, sheetCard, fill)
                            }
                        }
                    ExportCard(
                        name = CardIo.nameFor(card),
                        xMm = Units.pxToMm(area.left - bleed.left),
                        yMm = Units.pxToMm(area.top - bleed.top),
                        widthMm = Units.pxToMm(area.width + bleed.left + bleed.right),
                        heightMm = Units.pxToMm(area.height + bleed.top + bleed.bottom),
                        layers = layers,
                    )
                }
            ExportPage(page + 1, layout.frame.widthMm, layout.frame.heightMm, pageSheets, onPage)
        }
    }

    private val LayerImage.sourceOrNull: String?
        get() = when (val source = source) {
            is ImageSource.FromFile -> source.file.absolutePath
            is ImageSource.FromWeb -> source.url
            is ImageSource.Pasted -> null
        }

    private fun kindOf(tag: LayerTag): ExportTag.Kind = when (tag) {
        LayerTag.COLOR -> ExportTag.Kind.COLOR
        LayerTag.OVERLAY -> ExportTag.Kind.OVERLAY
        LayerTag.WHITE -> ExportTag.Kind.WHITE
        LayerTag.DEPTH -> ExportTag.Kind.DEPTH
        else -> ExportTag.Kind.CUSTOM
    }
}

/**
 * Which [exporters] get the export button: the highest priority, and every one less than 1 below it, highest first
 * and then by label. [priority] is each one's, with the user's changes.
 */
fun buttonExporters(exporters: List<Exporter>, priority: (Exporter) -> Double): List<Exporter> {
    val sorted = byPriority(exporters, priority)
    val top = sorted.firstOrNull()?.let(priority) ?: return emptyList()
    return sorted.takeWhile { top - priority(it) < 1 }
}

/** [exporters] highest priority first, then by label. */
fun byPriority(exporters: List<Exporter>, priority: (Exporter) -> Double): List<Exporter> =
    exporters.sortedWith(compareByDescending<Exporter> { priority(it) }.thenBy { it.label.lowercase() })
