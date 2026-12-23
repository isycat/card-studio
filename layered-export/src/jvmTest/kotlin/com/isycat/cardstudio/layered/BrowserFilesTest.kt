package com.isycat.cardstudio.layered

import com.isycat.cardstudio.layered.afphoto.AfphotoWriter
import com.isycat.cardstudio.layered.afphoto.Archive
import com.isycat.cardstudio.layered.afphoto.PlainZlib
import com.isycat.cardstudio.layered.afphoto.Record
import com.isycat.cardstudio.layered.afphoto.SimpleZstd
import com.isycat.cardstudio.layered.afphoto.Table
import io.airlift.compress.zstd.ZstdDecompressor
import java.io.File
import java.util.zip.CRC32
import java.util.zip.Inflater
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the browser writes layered files with, checked against the desktop's own readers and writers. */
class BrowserFilesTest {
    private val template = javaClass.getResourceAsStream("/com/isycat/cardstudio/layered/afphoto/template.afphoto")!!.readBytes()

    // Runs a whole Zstandard block long, the bytes between them random, and the edges of blocks and frames.
    private val samples = listOf(
        ByteArray(0),
        byteArrayOf(7),
        ByteArray(1 shl 17) { 0 },
        Random(1).nextBytes(300_000),
        ByteArray(1_300_000) { i -> if (i in 200_000..900_000) 0 else (i * 31 % 251).toByte() },
        // Short and long runs among other bytes, a run at each end, and runs longer than a block.
        ByteArray(700_000) { i ->
            when {
                (i / 9) % 3 == 0 -> 5
                i % 50_000 < 300 -> 9
                else -> (i % 7).toByte()
            }
        },
        ByteArray(20) { if (it < 12) 0 else 1 },
        ByteArray(300_000) { if (it < 299_990) 3 else it.toByte() },
    )

    // What a picture's tiles are stored as: each byte the difference from the one before, of a gradient with a disc on it.
    private val tileDeltas = ByteArray(600 * 400) { i ->
        val x = i % 600
        val y = i / 600
        if ((x - 300) * (x - 300) + (y - 200) * (y - 200) <
            90 * 90
        ) {
            0
        } else if (x == 0) {
            (y / 3).toByte()
        } else {
            (if (x % 5 == 0) 1 else 0).toByte()
        }
    }

    @Test
    fun `the browser's Zstandard reads back with a full Zstandard reader, and is smaller`() {
        for (raw in samples + listOf(tileDeltas, ByteArray(200_000) { (it % 251).toByte() })) {
            val stored = SimpleZstd.encode(raw)
            val out = ByteArray(raw.size)
            val n = ZstdDecompressor().decompress(stored, 0, stored.size, out, 0, out.size)
            assertEquals(raw.size, n)
            assertContentEquals(raw, out)
        }
        assertTrue(SimpleZstd.encode(tileDeltas).size < tileDeltas.size / 10, "${SimpleZstd.encode(tileDeltas).size} of ${tileDeltas.size}")
        // Stored and repeated-byte blocks it reads back itself.
        val flat = ByteArray(2 shl 17) { if (it < 1 shl 17) 7 else 0 } + Random(2).nextBytes(1000)
        assertContentEquals(flat, SimpleZstd.decode(SimpleZstd.encode(flat), flat.size))
    }

    @Test
    fun `plain zlib reads back with Java's zlib`() {
        for (raw in samples) {
            val inflater = Inflater().apply { setInput(PlainZlib.encode(raw)) }
            val out = ByteArray(raw.size)
            var n = 0
            while (!inflater.finished()) n += inflater.inflate(out, n, out.size - n)
            assertEquals(raw.size, n)
            assertContentEquals(raw, out)
        }
    }

    @Test
    fun `the CRC-32 is Java's`() {
        for (raw in samples) assertEquals(CRC32().also { it.update(raw) }.value.toInt(), Crc32.of(raw))
        assertEquals(CRC32().also { it.update(byteArrayOf(1, 2, 3, 4)) }.value.toInt(), Crc32.of(byteArrayOf(1, 2), byteArrayOf(3, 4)))
    }

    /**
     * The template the web app serves (layered-export/src/wasmJsMain/resources/layered/template.afphoto) is this module's
     * own, with its document stored as it is: the browser has no Zstandard reader. `-PbrowserTemplate=<file>` writes it.
     */
    @Test
    fun `the browser's template is the desktop's, its document stored`() {
        val archive = Archive.load(template)
        val tables = archive.tables.map { table ->
            Table(
                table.records.map { r ->
                    if (r.name == "doc.dat") Record(r.id, r.flag, r.name, r.size, r.crc, 0, r.unk6, r.data()) else r
                },
                table.dirs,
                table.date,
                table.tag,
                table.u7,
                table.u10,
            )
        }
        archive.tables.clear()
        archive.tables += tables
        val expected = archive.toByteArray()
        System.getProperty("layered.browserTemplate")?.let { File(it).writeBytes(expected) }
        val served = File("src/wasmJsMain/resources/layered/template.afphoto").readBytes()
        assertContentEquals(expected, served, "Write it again with -PbrowserTemplate=<that file>")
        val doc = Archive.load(served).head().getValue("doc.dat")
        assertEquals(0, doc.comp)
        assertContentEquals(Archive.load(template).head().getValue("doc.dat").data(), doc.data())
    }

    @Test
    fun `the browser's template makes the same document as the desktop's`() {
        val served = File("src/wasmJsMain/resources/layered/template.afphoto").readBytes()
        fun document(template: ByteArray) =
            AfphotoWriter(template, 64, 48, now = 1, newId = { "ID" }, dateStamp = { "2026-01-01T00:00:00+0000" })
                .apply { add(PixelLayer("Frame", 2, 2, ByteArray(16) { -1 }, 3, 4)) }
                .write("card.afphoto", "")
        assertContentEquals(document(template), document(served))
    }
}
