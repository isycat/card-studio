@file:Suppress("MagicNumber") // The format's offsets, sizes and codes, as its layout gives them.

package com.isycat.cardstudio.layered.afphoto

import com.isycat.cardstudio.layered.ByteWriter
import com.isycat.cardstudio.layered.crc32
import com.isycat.cardstudio.layered.identityMap
import com.isycat.cardstudio.layered.latin1
import com.isycat.cardstudio.layered.leInt
import com.isycat.cardstudio.layered.leLong
import com.isycat.cardstudio.layered.leShort
import com.isycat.cardstudio.layered.nowSeconds

/**
 * One entry of an archive table. [flag] 0 is a new entry (named), 1 a new revision of an older id, 2 the id deleted.
 * [stored] is what the file holds (compressed as [comp]); [size] and [crc] are of the entry's data.
 */
internal class Record(
    val id: Int,
    val flag: Int,
    val name: String? = null,
    val size: Long = 0,
    val crc: Int = 0,
    val comp: Int = 0,
    val unk6: Int = STREAM_VERSION,
    val stored: ByteArray = ByteArray(0),
    /** Where it was read from, keeping a read file's own layout. */
    val offset: Long? = null,
) {
    /** The entry's data, checked against its size and CRC-32. */
    fun data(): ByteArray {
        val out = Codecs.decode(stored, comp, size.toInt())
        if (out.size.toLong() != size) throw AfphotoFormatException("${name ?: id}: ${out.size} bytes, the table says $size")
        if (crc32(out) != crc) throw AfphotoFormatException("${name ?: id}: CRC-32 mismatch")
        return out
    }

    companion object {
        /** A new entry holding [data], compressed as [comp]. */
        fun of(id: Int, name: String, data: ByteArray, comp: Int, unk6: Int = STREAM_VERSION): Record =
            Record(id, 0, name, data.size.toLong(), crc32(data), comp, unk6, Codecs.encode(data, comp))

        // doc.dat's stream version, written after every record.
        const val STREAM_VERSION = 26
    }
}

/** One save's file allocation table: its records, and its directories (name, names allocated). */
internal class Table(
    val records: List<Record>,
    val dirs: List<Pair<String, Long>>,
    val date: Long = nowSeconds(),
    val tag: String = "#FT4",
    val u7: Int = 0,
    val u10: Int = 0,
)

/**
 * An Affinity archive: a header, each save's entries and table, oldest first, then the thumbnail. All integers are
 * little-endian. Only what a new document needs is read and written: one or more saves of the current table kind.
 */
internal class Archive {
    var version = 11
    var flags = 0
    var kind = "nsrP"
    var saves = 1
    var nextId = 1
    var prot = 0

    /** Newest first. */
    val tables = mutableListOf<Table>()

    /** PNG bytes. */
    var thumbnail: ByteArray? = null

    /** Every live entry by name, as of the newest save. */
    fun head(): Map<String, Record> {
        val names = mutableMapOf<Int, String>()
        val latest = linkedMapOf<Int, Record>()
        for (table in tables.asReversed()) {
            for (record in table.records) {
                if (record.flag == 0) names[record.id] = record.name!!
                latest[record.id] = record
            }
        }
        return latest.filter { (id, record) -> record.flag != 2 && id in names }.entries
            .associate { (id, record) -> names.getValue(id) to record }
    }

    /**
     * Writes the archive. [byIds] lays each save's entries out in id order, as Affinity lays out a new document;
     * otherwise in the order they were read from. Offsets, sizes, counts and checksums are always computed.
     */
    fun write(out: ByteWriter, byIds: Boolean = true): Long {
        val layout = Layout()
        tables.asReversed().forEach { layout.save(it, byIds) }
        val thumb = thumbnail
        val thumbOffset = if (thumb != null) layout.pos else 0L
        if (thumb != null) {
            layout.put(
                LittleEndian().bytes(END).bytes(latin("Thmb"))
                    .u32(1).u32(thumb.size + THUMB_EXTRA).u32(THUMB_START).u32(0).u32(thumb.size).u8(1).bytes(thumb)
                    .toByteArray(),
            )
        }
        val header = LittleEndian().bytes(MAGIC).u16(version).u16(flags).bytes(latin(kind)).bytes(latin("#Inf"))
            .u64(layout.previous).u64(thumbOffset).u64(layout.payload).u64(layout.dead).u64(tables.first().date)
            .u32(saves).u32(nextId).bytes(latin("Prot")).u32(prot)
            .toByteArray()
        check(header.size == HEADER)
        out.write(header)
        out.write(layout.body)
        return layout.pos
    }

    /** The file after its header as it's laid out, save by save, with the running totals the tables record. */
    private class Layout {
        val body = ByteWriter()
        var pos = HEADER.toLong()
        var previous = 0L
        var payload = 0L
        var dead = 0L
        private val live = mutableMapOf<Int, Long>()

        fun put(bytes: ByteArray) {
            body.write(bytes)
            pos += bytes.size
        }

        /** One save: its entries, then its table. */
        fun save(table: Table, byIds: Boolean) {
            val offsets = entries(table, byIds)
            for (record in table.records) {
                live.remove(record.id)?.let { dead += it }
                if (record.flag != DELETED) {
                    live[record.id] = record.stored.size.toLong()
                    payload += record.stored.size
                }
            }
            val tableOffset = pos
            val records = records(table, offsets)
            val end = tableOffset + TABLE_HEADER + records.size
            val head = LittleEndian().bytes(latin(table.tag))
                .u64(previous).u64(table.date).u64(end).u64(payload).u64(dead)
                .u32(table.records.size).u32(table.u7).u32(records.size).u16(table.dirs.size).u8(table.u10)
            put(head.toByteArray())
            put(records)
            previous = tableOffset
        }

        /** Each entry: '#Fil', its stored bytes, FF FF FF FF. Returns where each one went. */
        private fun entries(table: Table, byIds: Boolean): Map<Record, Long> {
            val records = table.records.filter { it.flag != DELETED }
            val ordered = if (!byIds && records.all { it.offset != null }) records.sortedBy { it.offset } else records.sortedBy { it.id }
            val offsets = identityMap<Record, Long>()
            for (record in ordered) {
                if (record.comp and METHOD == 0 && record.stored.size.toLong() != record.size) {
                    throw AfphotoFormatException("A stored entry holds its size exactly")
                }
                offsets[record] = pos
                put(FIL)
                put(record.stored)
                put(END)
            }
            return offsets
        }

        /** A table's records, then its directories. */
        private fun records(table: Table, offsets: Map<Record, Long>): ByteArray {
            val bytes = LittleEndian()
            for (record in table.records) {
                bytes.u32(record.id).u8(record.flag)
                if (record.flag != DELETED) {
                    val storedSize = if (record.comp and METHOD != 0) record.stored.size.toLong() else record.size
                    bytes.u64(offsets.getValue(record)).u64(record.size).u64(storedSize).u32(record.crc).u8(record.comp)
                    bytes.u32(record.unk6).u32(crc32(record.stored))
                }
                if (record.flag == NAMED) bytes.string16(record.name!!)
            }
            for ((name, count) in table.dirs) {
                val utf8 = name.encodeToByteArray()
                bytes.u16(utf8.size).u16(0).u64(count).bytes(utf8)
            }
            return bytes.toByteArray()
        }
    }

    fun toByteArray(byIds: Boolean = true): ByteArray = ByteWriter().also { write(it, byIds) }.toByteArray()

    companion object {
        const val HEADER = 72
        private const val NAMED = 0
        private const val REVISED = 1
        private const val DELETED = 2
        private const val METHOD = 3
        private const val TABLE_HEADER = 59
        private const val THUMB_EXTRA = 13
        private const val THUMB_START = 29
        private val MAGIC = byteArrayOf(0x00, 0xFF.toByte(), 0x4B, 0x41)
        private val FIL = latin1("#Fil")
        private val END = byteArrayOf(-1, -1, -1, -1)
        private val TABLE_TAGS = listOf("#FAT", "#FT2", "#FT3", "#FT4")

        /** Reads [bytes]. Entries keep their stored bytes; nothing is decompressed yet. */
        fun load(bytes: ByteArray): Archive {
            val header = bytes.size >= HEADER && bytes.copyOfRange(0, 4).contentEquals(MAGIC) &&
                bytes.latin1(12, 4) == "#Inf" && bytes.latin1(64, 4) == "Prot"
            formatCheck(header) { "Not an Affinity file" }
            val archive = Archive()
            archive.version = bytes.leShort(4).toInt() and 0xFFFF
            archive.flags = bytes.leShort(6).toInt() and 0xFFFF
            archive.kind = bytes.latin1(8, 4)
            val firstTable = bytes.leLong(16)
            val thumb = bytes.leLong(24)
            archive.saves = bytes.leInt(56)
            archive.nextId = bytes.leInt(60)
            archive.prot = bytes.leInt(68)
            var next = firstTable
            val seen = mutableSetOf<Long>()
            while (next != 0L) {
                formatCheck(seen.add(next) && seen.size <= MAX_TABLES) { "Tables form a cycle" }
                val (table, older) = readTable(bytes, next.toInt())
                archive.tables += table
                next = older
            }
            if (thumb != 0L) {
                val at = thumb.toInt()
                formatCheck(bytes.latin1(at + 4, 4) == "Thmb") { "Thumbnail record" }
                val n = bytes.leInt(at + 24)
                archive.thumbnail = bytes.copyOfRange(at + THUMB_START, at + THUMB_START + n)
            }
            return archive
        }

        private fun readTable(bytes: ByteArray, at: Int): Pair<Table, Long> {
            val tag = bytes.latin1(at, 4)
            val level = TABLE_TAGS.indexOf(tag) + 1
            if (level == 0) throw AfphotoFormatException("No table at $at")
            val older = bytes.leLong(at + 4)
            val date = bytes.leLong(at + 12)
            val count = bytes.leInt(at + 44)
            val u7 = bytes.leInt(at + 48)
            val dirCount = bytes.leShort(at + 56).toInt() and 0xFFFF
            val u10 = bytes[at + 58].toInt() and 0xFF
            var p = at + TABLE_HEADER
            val records = ArrayList<Record>(count)
            repeat(count) {
                val (record, next) = readRecord(bytes, p, level)
                records += record
                p = next
            }
            val dirs = (0 until dirCount).map {
                val n = bytes.leShort(p).toInt() and 0xFFFF
                val names = bytes.leLong(p + 4)
                val name = bytes.decodeToString(p + 12, p + 12 + n)
                p += 12 + n
                name to names
            }
            return Table(records, dirs, date, tag, u7, u10) to older
        }

        /** The record at [at] in a table of [level], and where the next one starts. */
        private fun readRecord(bytes: ByteArray, at: Int, level: Int): Pair<Record, Int> {
            val id = bytes.leInt(at)
            val flag = bytes[at + 4].toInt() and 0xFF
            var p = at + 5
            if (flag == DELETED) return Record(id, flag) to p
            if (flag != NAMED && flag != REVISED) throw AfphotoFormatException("Unknown record flag $flag")
            val offset = bytes.leLong(p)
            val size = bytes.leLong(p + 8)
            val storedSize = bytes.leLong(p + 16)
            val crc = bytes.leInt(p + 24)
            var comp = bytes[p + 28].toInt() and 0xFF
            p += 29
            var unk6 = Record.STREAM_VERSION
            if (level >= 2) {
                unk6 = bytes.leInt(p)
                p += 4
            }
            if (level >= 4) p += 4
            if (level <= 2) comp = OLD_METHODS[comp] ?: 0 // older tables number the methods
            if (bytes.latin1(offset.toInt(), 4) != "#Fil") throw AfphotoFormatException("Entry $id has no #Fil")
            val start = offset.toInt() + 4
            val stored = bytes.copyOfRange(start, start + (if (comp and METHOD != 0) storedSize else size).toInt())
            var name: String? = null
            if (flag == NAMED) {
                val n = bytes.leShort(p).toInt() and 0xFFFF
                name = bytes.decodeToString(p + 2, p + 2 + n)
                p += 2 + n
            }
            return Record(id, flag, name, size, crc, comp, unk6, stored, offset) to p
        }

        private val OLD_METHODS = mapOf(1 to 0x01, 2 to 0x41, 3 to 0x81, 4 to 0xC1)
        private const val MAX_TABLES = 4096
    }
}

private fun latin(s: String): ByteArray = latin1(s)

/** A little-endian byte builder. */
internal class LittleEndian {
    private val out = ByteWriter()

    fun u8(v: Int) = apply { out.write(v) }

    fun u16(v: Int) = apply {
        out.write(v)
        out.write(v ushr 8)
    }

    fun u32(v: Int) = apply { repeat(4) { out.write(v ushr (8 * it)) } }

    fun u64(v: Long) = apply { repeat(8) { out.write((v ushr (8 * it)).toInt()) } }

    fun bytes(b: ByteArray) = apply { out.write(b) }

    fun string16(s: String) = apply {
        val b = s.encodeToByteArray()
        u16(b.size)
        bytes(b)
    }

    fun toByteArray(): ByteArray = out.toByteArray()
}
