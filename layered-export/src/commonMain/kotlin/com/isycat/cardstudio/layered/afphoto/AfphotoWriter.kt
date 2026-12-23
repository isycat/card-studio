package com.isycat.cardstudio.layered.afphoto

import com.isycat.cardstudio.layered.Composite
import com.isycat.cardstudio.layered.PixelLayer
import com.isycat.cardstudio.layered.Rgba
import com.isycat.cardstudio.layered.identitySet
import com.isycat.cardstudio.layered.localStamp
import com.isycat.cardstudio.layered.newDocumentId
import com.isycat.cardstudio.layered.nowSeconds

/**
 * A new Affinity Photo document of pixel layers, built from an Affinity-saved [template]: the template's document-level
 * objects (settings, colour management, styles, export setup) are kept, and its canvas size, layer list and pixels are
 * replaced. Each new layer is a copy of the template's plain pixel layer with its own name, place and bitmap, and every
 * object is of a kind, with fields in the layout, that Affinity itself wrote.
 *
 * [now] (seconds), [newId] and [dateStamp] are the clock, the canvas's id and how the file's dates are written (in the
 * system's time zone).
 */
internal class AfphotoWriter(
    template: ByteArray,
    private val width: Int,
    private val height: Int,
    private val now: Long = nowSeconds(),
    private val newId: () -> String = ::newDocumentId,
    private val dateStamp: (Long) -> String = ::localStamp,
) {
    private val prot: Int
    private val stream: ObjectStream
    private val root: Obj
    private val docn: Obj
    private val spread: Obj
    private val protoLayer: Obj
    private val protoBitmap: Obj
    private val protoBlock: Obj
    private val oldLayers: Set<Obj>
    private val resources: List<Obj>
    private val layers = mutableListOf<Obj>()
    private val placed = mutableListOf<PixelLayer>()
    private val records = mutableListOf<Record>()
    private var nextId = 2 // 1 is doc.dat
    private var dirCount = 0 // d/ names, counted from 1

    init {
        val archive = Archive.load(template)
        prot = archive.prot
        stream = ObjectStream.parse(archive.head().getValue("doc.dat").data())
        root = stream.root
        if (root.field("DDRF")?.let(Fields::enumOf) != (0 to 0)) throw AfphotoFormatException("The template isn't an RGBA 8-bit document")
        docn = root.child("DocR") ?: throw AfphotoFormatException("The template has no document")
        val spreads = docn.objects("Chld")
        spread = spreads.singleOrNull() ?: throw AfphotoFormatException("The template must have one canvas")
        if (spread.cls != "Sprd" || spread.child("SpMd")?.objects("PagR")?.size != 1) {
            throw AfphotoFormatException("The template's canvas must have one page")
        }
        val (layer, bitmap, block) = prototype()
        protoLayer = layer
        protoBitmap = bitmap
        protoBlock = block
        oldLayers = identitySet(spread.objects("Chld").filterNotNull().flatMap { top -> stream.objects(top).filter(::isNode) })
        spread.set("Chld", ObjArray(mutableListOf()))
        val outside = identitySet(stream.objects())
        resources = stream.objects(protoLayer).filter { it in outside }
    }

    private fun isNode(o: Obj) = "Node" in stream.chain(o.cls)

    /**
     * The first plain pixel layer: RGBA 8-bit, moved (Xfrm), no effects, adjustments, children or blend mode, with mip
     * levels and an alpha tile listing Rect and IRct, so every field a layer needs is in Affinity's own layout.
     */
    private fun prototype(): Triple<Obj, Obj, Obj> {
        for (o in stream.objects(spread)) {
            if (!isPlainLayer(o)) continue
            val bitmap = o.child("Bitm")?.takeIf(::isPlainBitmap) ?: continue
            val block = bitmap.objects("Idx4").filterNotNull().firstOrNull { b -> b.fields.map { it.tag } == ALPHA_BLOCK }
            if (block != null) return Triple(o, bitmap, block)
        }
        throw AfphotoFormatException("The template has no plain RGBA 8-bit pixel layer to copy")
    }

    private fun isPlainLayer(o: Obj): Boolean = o.cls == "Rstr" &&
        o.field("Xfrm") != null &&
        o.field("Blnd") == null &&
        listOf("FiEf", "AdCh", "Chld").all { Fields.isEmpty(o.field(it)) } &&
        o.field("Opac")?.let(Fields::number) == 1.0

    private fun isPlainBitmap(bitmap: Obj): Boolean = bitmap.cls == "DyBm" &&
        bitmap.field("Frmt")?.let(Fields::enumOf) == RGBA8 &&
        bitmap.field("Bckg") == null &&
        bitmap.field(Bitmaps.mipTag("MW", 1, 1)) != null

    /** A pixel layer above the ones added before. */
    fun add(pixels: PixelLayer) {
        val layer = ObjectStream.clone(protoLayer, keep = listOf(protoBitmap) + resources)
        layer.setValue("Desc", pixels.name)
        layer.setValue("Visi", true)
        layer.setValue("Xfrm", doubleArrayOf(1.0, 0.0, pixels.x.toDouble(), 0.0, 1.0, pixels.y.toDouble()))
        // As Affinity: a layer that isn't moved has no Xfrm.
        if (pixels.x == 0 && pixels.y == 0) layer.remove("Xfrm")
        layer.set("Bitm", bitmap(pixels.picture))
        layer.setValue("BitR", pixels.opaqueBounds()?.toIntArray() ?: EMPTY_RECT)
        layer.setValue("BitI", intArrayOf(0, 0, pixels.width, pixels.height))
        layers += layer
        placed += pixels
    }

    /** The next tile entry's id and name: d/ and a counter in hex, lowest digit first. */
    private fun nextName(): Pair<Int, String> {
        dirCount++
        nextId++
        return (nextId - 1) to "d/" + dirCount.toString(HEX).reversed()
    }

    /** A Blck for a tile with data, and its archive record. Level 0: Rect, and IRct for alpha; mips: Data only. */
    private fun block(tile: ByteArray, alpha: Boolean, level: Int): Obj {
        val codes = protoBlock.fields.associate { it.tag!! to it.code }
        val (id, name) = nextName()
        records += Record.of(id, name, tile, Codecs.TILE, stream.extra)
        val fields = mutableListOf<Field>()
        if (level == 0) {
            fields += field(codes, "Rect", Bitmaps.boundsWithout(tile, Bitmaps.NONE)!!)
            if (alpha) fields += field(codes, "IRct", Bitmaps.boundsWithout(tile, Bitmaps.ALL)!!)
        }
        val dataTag = Fields.entryName(protoBlock.field("Data")!!).tag
        fields += field(codes, "Data", EntryName(name, dataTag))
        return Obj("shared", "Blck", stream.classes.getValue("Blck").ver, fields)
    }

    /** A field [tag] holding [value], of the type [codes] gives [kind] (the tag itself unless said). */
    private fun field(codes: Map<String, Int>, tag: String, value: Any, kind: String = tag): Field =
        Field(codes.getValue(kind), tag, Fields.encode(codes.getValue(kind), value))

    /** One channel at one level: its tile grid's width and height, its blocks and its tile states. */
    private class Channel(val tilesWide: Int, val tilesHigh: Int, val blocks: List<Obj>, val states: ByteArray)

    private fun channels(picture: Rgba, level: Int, previous: List<Channel>?): List<Channel> = (0 until Bitmaps.CHANNELS).map { c ->
        val tw = Bitmaps.tiles(picture.width)
        val th = Bitmaps.tiles(picture.height)
        val states = ByteArray(tw * th)
        val blocks = mutableListOf<Obj>()
        for (i in states.indices) {
            val tile = Bitmaps.tile(picture, c, i % tw, i / tw)
            var state = Bitmaps.state(tile)
            // A mip tile whose sources held something, though it averaged out to nothing.
            if (state == Bitmaps.ZERO && previous != null && sourcesHeld(previous[c], i % tw, i / tw)) state = Bitmaps.HAD_DATA
            if (state == Bitmaps.ENTRY) blocks += block(tile, c == ALPHA, level)
            states[i] = state.toByte()
        }
        Channel(tw, th, blocks, states)
    }

    private fun sourcesHeld(source: Channel, tx: Int, ty: Int): Boolean = (0 until SOURCES).any { k ->
        val sx = 2 * tx + (k and 1)
        val sy = 2 * ty + (k shr 1)
        sx < source.tilesWide && sy < source.tilesHigh && source.states[sy * source.tilesWide + sx] != Bitmaps.NONE
    }

    /** The template's bitmap field codes by kind: TWi, THi, Idx, Sta, MW, MH, MI, MT and the rest by tag. */
    private fun codes(bitmap: Obj): Map<String, Int> = bitmap.fields.associate { f ->
        val tag = f.tag!!
        (if (tag.take(2) in MIP_KINDS) tag.take(2) else tag.trimEnd('1', '2', '3', '4')) to f.code
    }

    private fun baseFields(bitmap: Obj): MutableList<Field> =
        bitmap.fields.filter { it.tag in BASE_FIELDS }.mapTo(mutableListOf()) { Field(it.code, it.tag, it.value) }

    /** A DyBm holding [picture], its fields in the template's order and types. */
    private fun bitmap(picture: Rgba): Obj {
        val codes = codes(protoBitmap)
        val fields = baseFields(protoBitmap)
        val bitmap = sized(Obj("shared", "DyBm", protoBitmap.ver, fields), picture.width, picture.height)
        val level0 = channels(picture, 0, null)
        level0.forEachIndexed { i, ch -> fields += levelFields(codes, i + 1, ch) }
        var previous = picture
        var states = level0
        repeat(Bitmaps.mipSizes(picture.width, picture.height).size) { index ->
            previous = Bitmaps.downsample(previous)
            val channels = channels(previous, index + 1, states)
            channels.forEachIndexed { i, ch -> fields += mipFields(codes, index + 1, i + 1, ch) }
            states = channels
        }
        return bitmap
    }

    /** [bitmap], [w] x [h], with no spare tiles: the grid is just the bitmap. */
    private fun sized(bitmap: Obj, w: Int, h: Int): Obj = bitmap.apply {
        setValue("BmpW", w)
        setValue("BmpH", h)
        setValue("LInf", 0)
        setValue("TInf", 0)
    }

    private fun levelFields(codes: Map<String, Int>, c: Int, ch: Channel) = listOf(
        field(codes, "TWi$c", ch.tilesWide, "TWi"),
        field(codes, "THi$c", ch.tilesHigh, "THi"),
        Field(codes.getValue("Idx"), "Idx$c", ObjArray(ch.blocks.toMutableList())),
        field(codes, "Sta$c", ch.states, "Sta"),
    )

    private fun mipFields(codes: Map<String, Int>, level: Int, c: Int, ch: Channel) = listOf(
        field(codes, Bitmaps.mipTag("MW", level, c), ch.tilesWide, "MW"),
        field(codes, Bitmaps.mipTag("MH", level, c), ch.tilesHigh, "MH"),
        Field(codes.getValue("MI"), Bitmaps.mipTag("MI", level, c), ObjArray(ch.blocks.toMutableList())),
        field(codes, Bitmaps.mipTag("MT", level, c), ch.states, "MT"),
    )

    /** An empty channel [tw] x [th] tiles. */
    private fun emptyChannel(tw: Int, th: Int) = Channel(tw, th, emptyList(), ByteArray(tw * th))

    /** A selection raster (SRst) for the new canvas: empty, canvas-sized, its fields in the template's layout. */
    private fun selectionBitmap(selection: Obj) {
        val old = selection.child("Bitm") ?: throw AfphotoFormatException("A selection without a bitmap")
        val codes = codes(old)
        val fields = baseFields(old)
        fields += levelFields(codes, 1, emptyChannel(Bitmaps.tiles(width), Bitmaps.tiles(height)))
        Bitmaps.mipSizes(width, height).forEachIndexed { index, (mw, mh) ->
            fields += mipFields(codes, index + 1, 1, emptyChannel(Bitmaps.tiles(mw), Bitmaps.tiles(mh)))
        }
        selection.set("Bitm", sized(Obj("shared", old.cls, old.ver, fields), width, height))
        selection.setValue("BitR", EMPTY_RECT)
        selection.setValue("BitI", intArrayOf(0, 0, width, height))
        selection.remove("Xfrm") // canvas-sized at the origin, as in a new document
    }

    /** The canvas size, the layer list, the selection and the file's own description. */
    private fun canvas(fileName: String, folder: String) {
        spread.set("Chld", ObjArray(layers.toMutableList<Obj?>()))
        spread.remove("bbxs") // kept only after a canvas resize; absent in new documents
        spread.setValue("MiID", newId())
        spread.child("SpMd")!!.objects("PagR")[0]!!.setValue("rctp", doubleArrayOf(0.0, 0.0, width.toDouble(), height.toDouble()))
        spread.child("SlcP")!!.setValue("SRct", intArrayOf(0, 0, width, height))
        for (tag in listOf("RasS", "Ras2")) selectionBitmap(spread.child(tag)!!)
        docn.setValue("DfSz", doubleArrayOf(width.toDouble(), height.toDouble()))
        val selection = root.child("CSel")!!
        val items = selection.objects("Itms")
        if (layers.isNotEmpty() && items.size == 1) {
            // The top layer selected, as after adding it.
            items[0]!!.set("Objt", layers.last())
            items[0]!!.set("SubS", ObjArray(mutableListOf()))
        } else {
            selection.set("Itms", ObjArray(mutableListOf()))
        }
        selection.set("Layr", spread)
        root.set("CLyr", spread)
        root.set("EdRt", spread)
        val metadata = docn.child("DCMD")!!
        metadata.setValue("FlNm", fileName)
        metadata.setValue("Path", folder.replace('/', '\\'))
        metadata.setValue("CrDt", now)
        metadata.setValue("SvDt", now)
        metadata.setValue("SvCt", 1)
        val stamp = dateStamp(now)
        val title = xml(fileName.substringBeforeLast("."))
        val xmp = Fields.string(metadata.field("XMPD")!!)
            .replace(CREATE_DATE) { it.groupValues[1] + stamp }
            .replace(DATE_CREATED) { it.groupValues[1] + stamp }
            .replace(TITLE) { it.groupValues[1] + title }
        metadata.setValue("XMPD", xmp)
    }

    /** Nothing of the template's own layers may survive, and every entry the stream names must be written. */
    private fun checkReferences() {
        val names = records.map { it.name }.toSet()
        for (o in stream.objects()) {
            if (o in oldLayers) throw AfphotoFormatException("A template layer is still referenced: $o")
            val missing = o.fields.filter { it.code == ENTRY_NAME }.firstOrNull { Fields.entryName(it).name !in names }
            if (missing != null) throw AfphotoFormatException("${o.cls}.${missing.tag} names an entry that isn't written")
        }
    }

    /** The document, described as the file [fileName] in [folder] (both go in the document; the folder may be ""). */
    fun write(fileName: String, folder: String): ByteArray {
        canvas(fileName, folder)
        checkReferences()
        val doc = stream.toByteArray()
        val all = listOf(Record.of(1, "doc.dat", doc, Codecs.DOCUMENT, stream.extra)) + records
        val archive = Archive()
        // As a one-save file Affinity wrote.
        archive.flags = 0
        archive.saves = 2
        archive.nextId = nextId
        archive.prot = prot
        archive.tables += Table(all, if (dirCount > 0) listOf("d/" to dirCount.toLong()) else emptyList(), now)
        archive.thumbnail = Thumbnail.of(Composite(width, height, placed))
        return archive.toByteArray()
    }

    private fun <T> identitySet(items: Collection<T>): Set<T> = identitySet<T>().apply { addAll(items) }

    private fun xml(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private companion object {
        val EMPTY_RECT = IntArray(4) { -2147483647 }
        val BASE_FIELDS = setOf("Frmt", "BmpW", "BmpH", "DelA", "MipM", "LInf", "TInf")
        val MIP_KINDS = setOf("MW", "MH", "MI", "MT")
        val ALPHA_BLOCK = listOf("Rect", "IRct", "Data")
        val RGBA8 = 0 to 0
        const val ALPHA = 3
        const val SOURCES = 4
        const val HEX = 16
        const val ENTRY_NAME = 0x33
        val CREATE_DATE = Regex("(<xmp:CreateDate>)[^<]*")
        val DATE_CREATED = Regex("(<photoshop:DateCreated>)[^<]*")
        val TITLE = Regex("(<rdf:li xml:lang=\"x-default\">)[^<]*")
    }
}
