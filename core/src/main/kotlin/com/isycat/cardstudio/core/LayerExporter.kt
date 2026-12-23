package com.isycat.cardstudio.core

import org.w3c.dom.Element
import java.awt.Graphics2D
import java.awt.Point
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageTypeSpecifier
import javax.imageio.metadata.IIOMetadataNode
import kotlin.math.roundToInt

/** One image a card prints on a layer, and what's done to it once it's at its printed size. */
data class Print(val image: BufferedImage, val processing: Processing = Processing.NONE) {
    companion object
}

/**
 * One exported layer: the stem of its file name, and each card's images for it, bottom first, merged in that order
 * (none where a card doesn't have the layer).
 */
data class SheetLayer(val name: String, val prints: List<List<Print>>) {
    companion object {
        /** A layer with at most one unprocessed image per card. */
        fun of(name: String, images: List<BufferedImage?>) = SheetLayer(name, Print.each(images))
    }
}

/** One unprocessed [Print] per card that has an image, none for the nulls. */
fun Print.Companion.each(images: List<BufferedImage?>): List<List<Print>> = images.map { listOfNotNull(it?.let(::Print)) }

/**
 * Renders one full-resolution sheet per layer (and per page when cards overflow a page).
 * Every card's images for a layer land on that layer's sheet, centred in the card's slot and scaled to the card's
 * printed size, one over another; cards without one leave their slot empty. With a [Fill], each image's edge pixels
 * are stretched out into the gaps around its card (see [areas]). An image with [Processing] is processed after that,
 * bleed and all, so its dots run on into the gaps rather than being stretched into streaks.
 */
object LayerExporter {
    private const val MM_PER_METRE = 1000

    /**
     * Draws [prints] (indexed by card, each card's bottom first) at their placements on [page]. [cards] says what
     * size each card prints at; a card missing from it prints its images at the largest one's own size. [name] only
     * labels errors.
     */
    fun render(
        layout: Layout,
        prints: List<List<Print>>,
        page: Int,
        name: String = "layer",
        cards: List<SheetCard?> = emptyList(),
        fill: Fill? = null,
    ): BufferedImage {
        val sheetCards =
            prints.indices.map { i ->
                cards.getOrNull(i) ?: CardSize.slot(prints[i].map { CardSize(it.image.width, it.image.height) })?.let { SheetCard(it) }
            }
        val sheet = BufferedImage(layout.frame.widthPx, layout.frame.heightPx, BufferedImage.TYPE_INT_ARGB)
        val g = sheet.createGraphics()
        try {
            layout.areas(sheetCards, page, fill).forEach { area ->
                val card = sheetCards[area.cardIndex] ?: return@forEach
                prints.getOrNull(area.cardIndex).orEmpty().forEach { print ->
                    val size = card.scaled(CardSize(print.image.width, print.image.height))
                    require(size.widthPx <= layout.slot.widthPx && size.heightPx <= layout.slot.heightPx) {
                        "Card ${area.cardIndex + 1} $name is ${size.widthPx}x${size.heightPx}px, " +
                            "bigger than its ${layout.slot.widthPx}x${layout.slot.heightPx}px slot"
                    }
                    g.drawPrint(layout, area, print, card, fill)
                }
            }
        } finally {
            g.dispose()
        }
        return sheet
    }

    /**
     * One card's image for one layer on its own, as [render] draws it on the sheet: scaled to the card's printed size,
     * with [fill], squared off and stretched out by the card's bleed, and then processed. It's the size of [area] with
     * its bleed, and an image smaller than its card is centred in it.
     */
    fun renderCard(layout: Layout, area: CardArea, print: Print, card: SheetCard, fill: Fill? = null): BufferedImage {
        val bleed = area.bleed
        val out = BufferedImage(area.width + bleed.left + bleed.right, area.height + bleed.top + bleed.bottom, BufferedImage.TYPE_INT_ARGB)
        val g = out.createGraphics()
        try {
            g.drawCard(layout, area, print.image, card, fill, Point(area.left - bleed.left, area.top - bleed.top))
        } finally {
            g.dispose()
        }
        LayerProcessing.processInPlace(out, print.processing)
        return out
    }

    /** Draws [print] where it prints in [area]: straight onto the sheet, or rendered on its own first to be processed. */
    private fun Graphics2D.drawPrint(layout: Layout, area: CardArea, print: Print, card: SheetCard, fill: Fill?) {
        if (print.processing.isNone) {
            drawCard(layout, area, print.image, card, fill)
        } else {
            drawImage(renderCard(layout, area, print, card, fill), area.left - area.bleed.left, area.top - area.bleed.top, null)
        }
    }

    /** Draws [card]'s [image] where it prints in [area], with its edges stretched out by the bleed, [origin] at 0, 0. */
    private fun Graphics2D.drawCard(
        layout: Layout,
        area: CardArea,
        image: BufferedImage,
        card: SheetCard,
        fill: Fill?,
        origin: Point = Point(0, 0),
    ) {
        val placement = layout.placements.first { it.cardIndex == area.cardIndex }
        val size = card.scaled(CardSize(image.width, image.height))
        val scaled = Scaling.scaled(image, size.widthPx, size.heightPx)
        val x = layout.imageX(placement, size.widthPx) - origin.x
        val y = layout.imageY(placement, size.heightPx) - origin.y
        if (fill == null) {
            drawImage(scaled, x, y, null)
            return
        }
        // With fill on, rounded corners are squared off and the soft rim painted over, so the stretched edges meet the
        // card and each other without notches or seams.
        val source = EdgeFill.prepare(scaled)
        drawImage(source.image, x, y, null)
        // Stretch this image's edges out to the card's filled area (an image smaller than its card goes further).
        val bleed = area.bleed
        if (bleed != Bleed.NONE) {
            val left = area.left - origin.x
            val top = area.top - origin.y
            drawEdges(
                source,
                x,
                y,
                Bleed(
                    left = (x - (left - bleed.left)).coerceAtLeast(0),
                    top = (y - (top - bleed.top)).coerceAtLeast(0),
                    right = (left + area.width + bleed.right - (x + scaled.width)).coerceAtLeast(0),
                    bottom = (top + area.height + bleed.bottom - (y + scaled.height)).coerceAtLeast(0),
                ),
            )
        }
    }

    /**
     * Stretches [source]'s edge colours outward by [by] on each side, with its image drawn at [x], [y]; the corners
     * between are filled as [FillSource.corner] says.
     */
    private fun Graphics2D.drawEdges(source: FillSource, x: Int, y: Int, by: Bleed) {
        val w = source.image.width
        val h = source.image.height
        val strips = source.strips
        fun strip(image: BufferedImage, dx1: Int, dy1: Int, dx2: Int, dy2: Int) {
            if (dx2 > dx1 && dy2 > dy1) drawImage(image, dx1, dy1, dx2, dy2, 0, 0, image.width, image.height, null)
        }
        strip(strips.left, x - by.left, y, x, y + h)
        strip(strips.right, x + w, y, x + w + by.right, y + h)
        strip(strips.top, x, y - by.top, x + w, y)
        strip(strips.bottom, x, y + h, x + w, y + h + by.bottom)
        fun corner(right: Boolean, bottom: Boolean, width: Int, height: Int, left: Int, top: Int) {
            if (width <= 0 || height <= 0) return
            val patch = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            for (j in 0 until height) {
                for (i in 0 until width) {
                    // Distances out from the card's corner, sideways and up or down, as shares of the gap's (cross-
                    // multiplied): the two edges meet on the line from the card's corner to the fill's.
                    val across = if (right) i + 1 else width - i
                    val down = if (bottom) j + 1 else height - j
                    patch.setRGB(i, j, source.corner(right, bottom, across * height, down * width))
                }
            }
            drawImage(patch, left, top, null)
        }
        corner(right = false, bottom = false, by.left, by.top, x - by.left, y - by.top)
        corner(right = true, bottom = false, by.right, by.top, x + w, y - by.top)
        corner(right = false, bottom = true, by.left, by.bottom, x - by.left, y + h)
        corner(right = true, bottom = true, by.right, by.bottom, x + w, y + h)
    }

    /**
     * Writes every layer/page sheet into [dir] as `<name>.png` (`<name>-page-N.png` when cards overflow a page) and
     * returns the files in layer, then page order. Layers that share a name get a numbered suffix rather than
     * overwriting each other.
     */
    fun export(
        layout: Layout,
        layers: List<SheetLayer>,
        dir: File,
        cards: List<SheetCard?> = emptyList(),
        fill: Fill? = null,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<File> {
        require(layout.fits) { "Cards don't fit on ${layout.frame.name} with this spacing" }
        dir.mkdirs()
        val pages = layout.pageCount
        val total = layers.size * pages
        var done = 0
        onProgress(done, total)
        return uniqueNames(layers.map { it.name }).zip(layers).flatMap { (name, layer) ->
            (0 until pages).map { page ->
                val suffix = if (pages > 1) "-page-${page + 1}" else ""
                val file = File(dir, "$name$suffix.png")
                writePng(render(layout, layer.prints, page, name, cards, fill), file)
                onProgress(++done, total)
                file
            }
        }
    }

    private fun uniqueNames(names: List<String>): List<String> {
        val seen = mutableMapOf<String, Int>()
        return names.map { name ->
            val count = seen.merge(name.lowercase(), 1, Int::plus)!!
            if (count == 1) name else "$name-$count"
        }
    }

    /** Writes a PNG tagged with the print resolution so it opens at the correct physical size. */
    fun writePng(image: BufferedImage, file: File, pxPerMm: Double = Units.PX_PER_MM) {
        val writer = ImageIO.getImageWritersByFormatName("png").next()
        try {
            val param = writer.defaultWriteParam
            val metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image), param)
            val format = "javax_imageio_png_1.0"
            val pxPerMetre = (pxPerMm * MM_PER_METRE).roundToInt().toString()
            val phys =
                IIOMetadataNode("pHYs").apply {
                    setAttribute("pixelsPerUnitXAxis", pxPerMetre)
                    setAttribute("pixelsPerUnitYAxis", pxPerMetre)
                    setAttribute("unitSpecifier", "meter")
                }
            val root = IIOMetadataNode(format).apply { appendChild(phys) }
            metadata.mergeTree(format, root)
            file.delete()
            ImageIO.createImageOutputStream(file).use { out ->
                writer.output = out
                writer.write(null, IIOImage(image, null, metadata), param)
            }
        } finally {
            writer.dispose()
        }
    }

    /** Reads back the pHYs resolution of a PNG in pixels per mm, or null when absent. */
    fun readPxPerMm(file: File): Double? {
        ImageIO.createImageInputStream(file).use { input ->
            val reader = ImageIO.getImageReaders(input).next()
            try {
                reader.input = input
                val root = reader.getImageMetadata(0).getAsTree("javax_imageio_png_1.0") as Element
                val phys = root.getElementsByTagName("pHYs").item(0) as? Element ?: return null
                return phys.getAttribute("pixelsPerUnitXAxis").toDouble() / MM_PER_METRE
            } finally {
                reader.dispose()
            }
        }
    }
}
