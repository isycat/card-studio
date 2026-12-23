package com.isycat.cardstudio.layered

import com.isycat.cardstudio.layered.afphoto.AfphotoWriter
import com.isycat.cardstudio.layered.afphoto.Archive
import com.isycat.cardstudio.layered.afphoto.Bitmaps
import com.isycat.cardstudio.layered.afphoto.Fields
import com.isycat.cardstudio.layered.afphoto.Obj
import com.isycat.cardstudio.layered.afphoto.ObjectStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LayeredFilesTest {
    private val template = javaClass.getResourceAsStream("/com/isycat/cardstudio/layered/afphoto/template.afphoto")!!.readBytes()

    /** A soft disc of [color] on transparency, partly transparent at its edge, the way card parts are. */
    private fun disc(name: String, w: Int, h: Int, color: Int, x: Int = 0, y: Int = 0): PixelLayer {
        val rgba = ByteArray(w * h * 4)
        val r = minOf(w, h) / 2.0 - 2
        for (py in 0 until h) {
            for (px in 0 until w) {
                val d = Math.hypot(px - w / 2.0 + 0.5, py - h / 2.0 + 0.5)
                val a = ((r - d) * 64).coerceIn(0.0, 255.0).toInt()
                val i = (py * w + px) * 4
                rgba[i] = (color shr 16).toByte()
                rgba[i + 1] = (color shr 8).toByte()
                rgba[i + 2] = color.toByte()
                rgba[i + 3] = a.toByte()
            }
        }
        return PixelLayer(name, w, h, rgba, x, y)
    }

    private fun noise(name: String, w: Int, h: Int, x: Int, y: Int): PixelLayer =
        PixelLayer(name, w, h, Random(w * 31 + h).nextBytes(w * h * 4), x, y)

    private val layers = listOf(
        PixelLayer("Background", 600, 840, ByteArray(600 * 840 * 4) { if (it % 4 == 3) -1 else 40 }),
        disc("Frame", 600, 840, 0xC08020),
        noise("Art", 300, 200, 150, 100),
        disc("Symbol", 40, 40, 0x202020, 520, 470),
        PixelLayer("Empty", 50, 50, ByteArray(50 * 50 * 4), -10, -10),
    )

    private fun afphoto(): ByteArray {
        val writer =
            AfphotoWriter(template, 600, 840, now = 1_792_576_560, newId = {
                "00000000-0000-0000-0000-000000000001"
            }, dateStamp = { STAMP.format(Instant.ofEpochSecond(it).atOffset(ZoneOffset.UTC)) })
        layers.forEach(writer::add)
        return writer.write("card.afphoto", File("card.afphoto").absoluteFile.parent.orEmpty())
    }

    @Test
    fun `the template reads and writes back to the same bytes`() {
        val archive = Archive.load(template)
        assertContentEquals(template, archive.toByteArray(byIds = false))
        val doc = archive.head().getValue("doc.dat").data()
        assertContentEquals(doc, ObjectStream.parse(doc).toByteArray())
    }

    @Test
    fun `an afphoto keeps every layer's name, place and pixels`() {
        val bytes = afphoto()
        val archive = Archive.load(bytes)
        assertContentEquals(bytes, archive.toByteArray(byIds = false))
        val head = archive.head()
        head.values.forEach { it.data() } // sizes and CRC-32s check out
        val stream = ObjectStream.parse(head.getValue("doc.dat").data())
        val spread = stream.root.child("DocR")!!.objects("Chld").single()!!
        val read = spread.objects("Chld").map { it!! }
        assertEquals(layers.map { it.name }, read.map { Fields.string(it.field("Desc")!!) })
        for ((layer, o) in layers.zip(read)) {
            val xfrm = o.field("Xfrm")?.let(Fields::doubles)
            if (layer.x == 0 &&
                layer.y == 0
            ) {
                assertNull(xfrm)
            } else {
                assertContentEquals(doubleArrayOf(1.0, 0.0, layer.x.toDouble(), 0.0, 1.0, layer.y.toDouble()), xfrm)
            }
            assertContentEquals(layer.rgba, pixels(head, o.child("Bitm")!!), layer.name)
        }
        val pages = spread.child("SpMd")!!.objects("PagR")
        assertContentEquals(doubleArrayOf(0.0, 0.0, 600.0, 840.0), Fields.doubles(pages[0]!!.field("rctp")!!))
        assertTrue(archive.thumbnail!!.size > 100)
    }

    /** A bitmap's level-0 pixels, RGBA, read back from its tiles. */
    private fun pixels(head: Map<String, com.isycat.cardstudio.layered.afphoto.Record>, bitmap: Obj): ByteArray {
        val w = Fields.int(bitmap.field("BmpW")!!)
        val h = Fields.int(bitmap.field("BmpH")!!)
        val out = ByteArray(w * h * 4)
        for (c in 1..4) {
            val tw = Fields.int(bitmap.field("TWi$c")!!)
            val states = Fields.u8s(bitmap.field("Sta$c")!!)
            val blocks = bitmap.objects("Idx$c").iterator()
            states.forEachIndexed { i, state ->
                val tx = i % tw
                val ty = i / tw
                val tile = when (state.toInt()) {
                    Bitmaps.ENTRY -> head.getValue(Fields.entryName(blocks.next()!!.field("Data")!!).name).data()
                    Bitmaps.FULL -> ByteArray(Bitmaps.TILE_BYTES) { -1 }
                    else -> ByteArray(Bitmaps.TILE_BYTES)
                }
                for (y in 0 until Bitmaps.TILE) {
                    for (x in 0 until Bitmaps.TILE) {
                        val px = tx * Bitmaps.TILE + x
                        val py = ty * Bitmaps.TILE + y
                        if (px < w && py < h) out[(py * w + px) * 4 + c - 1] = tile[y * Bitmaps.TILE + x]
                    }
                }
            }
        }
        return out
    }

    @Test
    fun `a psd keeps every layer cropped to what it covers`() {
        val data = DataInputStream(Psd.encode(600, 840, layers).inputStream())
        assertEquals("8BPS", String(ByteArray(4).also(data::readFully)))
        data.skipBytes(2 + 6 + 2)
        assertEquals(840, data.readInt())
        assertEquals(600, data.readInt())
        data.skipBytes(4)
        data.skipBytes(data.readInt())
        data.skipBytes(data.readInt())
        data.readInt() // layer and mask information
        data.readInt() // layer information
        assertEquals(-layers.size, data.readShort().toInt())
        val boxes = mutableListOf<IntArray>()
        val names = mutableListOf<String>()
        repeat(layers.size) {
            boxes += IntArray(4) { data.readInt() }
            val channels = data.readShort().toInt()
            data.skipBytes(channels * 6)
            data.skipBytes(12)
            val extra = ByteArray(data.readInt()).also(data::readFully)
            val nameLength = extra[8].toInt() and 0xFF
            names += String(extra, 9, nameLength, Charsets.ISO_8859_1)
        }
        assertEquals(layers.map { it.name }, names)
        // The art (noise) fills its box; the symbol is cropped to its disc; the empty layer has none.
        assertContentEquals(intArrayOf(100, 150, 300, 450), boxes[2])
        assertTrue(boxes[3][0] > 470 && boxes[3][2] < 510)
        assertContentEquals(intArrayOf(-10, -10, -10, -10), boxes[4])
    }

    @Test
    fun `packbits runs and literals unpack to the row`() {
        val row = byteArrayOf(1, 1, 1, 1, 2, 3, 4, 4, 5) + ByteArray(300) { 7 } + ByteArray(200) { it.toByte() }
        assertContentEquals(row, unpack(PackBits.pack(row)))
    }

    private fun unpack(packed: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < packed.size) {
            val n = packed[i++].toInt()
            if (n >= 0) {
                out.write(packed, i, n + 1)
                i += n + 1
            } else if (n != -128) {
                repeat(1 - n) { out.write(packed[i].toInt()) }
                i++
            }
        }
        return out.toByteArray()
    }

    /** Writes sample files for checking with other readers: `-Dlayered.out=<folder>`. */
    @Test
    fun `sample files for other readers`() {
        val dir = System.getProperty("layered.out")?.let(::File) ?: return
        dir.mkdirs()
        File(dir, "sample.afphoto").writeBytes(afphoto())
        LayeredFiles.writePsd(File(dir, "sample.psd"), 600, 840, layers)
        layers.forEach { File(dir, "${it.name}.rgba").writeBytes(it.rgba) }
    }

    private companion object {
        val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxx")
    }
}
