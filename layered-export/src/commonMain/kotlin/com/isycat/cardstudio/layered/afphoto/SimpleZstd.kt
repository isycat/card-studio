@file:Suppress("MagicNumber") // The format's tables, codes and bit layouts, as RFC 8878 gives them.

package com.isycat.cardstudio.layered.afphoto

import com.isycat.cardstudio.layered.ByteWriter

/**
 * Zstandard written in Kotlin, for the browser, which has no Zstandard library: frames of [ZSTD_WINDOW] at most with
 * Affinity's own header (no content size, no checksum, a 512 KiB window). Each block is the smallest of: compressed with
 * greedy LZ77 matches coded with the format's predefined tables (its literals stored as they are), stored as it is, or
 * one byte repeated. Written from RFC 8878; any Zstandard reader reads it.
 */
internal object SimpleZstd {
    fun encode(raw: ByteArray): ByteArray = Frames(raw).write()

    /** What frames of stored and repeated-byte blocks hold; compressed blocks aren't read here (the desktop reads them). */
    fun decode(stored: ByteArray, size: Int): ByteArray {
        val out = ByteWriter(size)
        var p = 0
        while (p < stored.size) {
            formatCheck(stored.copyOfRange(p, p + MAGIC.size).contentEquals(MAGIC)) { "Not a Zstandard frame" }
            formatCheck(stored[p + MAGIC.size].toInt() == 0) { "A Zstandard frame header this reader doesn't take" }
            p += FRAME_HEADER.size
            do {
                val h =
                    (stored[p].toInt() and 0xFF) or ((stored[p + 1].toInt() and 0xFF) shl 8) or ((stored[p + 2].toInt() and 0xFF) shl 16)
                p += HEADER
                val length = h ushr 3
                when ((h ushr 1) and 3) {
                    RAW -> out.write(stored, p, length).also { p += length }
                    RLE -> repeat(length) { out.write(stored[p].toInt()) }.also { p++ }
                    else -> throw AfphotoFormatException("Compressed Zstandard blocks aren't read here")
                }
            } while (h and 1 == 0)
        }
        return out.toByteArray()
    }

    /** [raw] written as frames, each block the smallest way, finding matches among what came before in its frame. */
    private class Frames(private val raw: ByteArray) {
        private val out = ByteWriter(raw.size / 2 + FRAME_HEADER.size + HEADER)
        private val matches = IntArray(1 shl HASH_LOG)

        fun write(): ByteArray {
            var frame = 0
            do {
                val end = minOf(raw.size, frame + ZSTD_WINDOW)
                out.write(FRAME_HEADER)
                matches.fill(-1)
                if (frame == end) header(out, 1 or (RAW shl 1))
                var at = frame
                while (at < end) {
                    val blockEnd = minOf(end, at + BLOCK)
                    block(frame, at, blockEnd, if (blockEnd == end) 1 else 0)
                    at = blockEnd
                }
                frame = end
            } while (frame < raw.size)
            return out.toByteArray()
        }

        // One block, raw[from until to], of the frame starting at [frame]: whichever way is smallest.
        private fun block(frame: Int, from: Int, to: Int, last: Int) {
            val length = to - from
            if ((from + 1 until to).all { raw[it] == raw[from] }) {
                header(out, last or (RLE shl 1) or (length shl 3))
                out.write(raw[from].toInt())
                return
            }
            val compressed = compressed(raw, frame, from, to, matches)
            if (compressed != null && compressed.size < length) {
                header(out, last or (COMPRESSED shl 1) or (compressed.size shl 3))
                out.write(compressed)
            } else {
                header(out, last or (RAW shl 1) or (length shl 3))
                out.write(raw, from, length)
            }
        }
    }

    /**
     * The block's contents compressed, or null when no match was found: greedy matches of [MIN_MATCH] bytes or more,
     * found by a hash of the next four bytes among everything before them in the frame, and the literals between them.
     */
    private fun compressed(raw: ByteArray, frame: Int, from: Int, to: Int, matches: IntArray): ByteArray? {
        val literals = ByteWriter(to - from)
        val sequences = Sequences()
        var anchor = from
        var at = from
        while (at + MIN_MATCH <= to) {
            val h = hash(raw, at)
            val candidate = matches[h]
            matches[h] = at
            if (candidate >= frame && (0 until MIN_MATCH).all { raw[candidate + it] == raw[at + it] }) {
                var length = MIN_MATCH
                while (at + length < to && raw[candidate + length] == raw[at + length]) length++
                literals.write(raw, anchor, at - anchor)
                sequences.add(at - anchor, at - candidate, length)
                val stop = at + length
                for (p in at + 1 until minOf(stop, to - MIN_MATCH + 1)) matches[hash(raw, p)] = p
                at = stop
                anchor = at
            } else {
                at++
            }
        }
        if (sequences.count == 0) return null
        literals.write(raw, anchor, to - anchor)
        val out = ByteWriter(to - from)
        literalsHeader(out, literals.size)
        out.write(literals)
        sequences.write(out)
        return out.toByteArray()
    }

    // A Raw_Literals_Block's header: its size in 5, 12 or 20 bits.
    private fun literalsHeader(out: ByteWriter, size: Int) {
        when {
            size < 32 -> out.write(size shl 3)
            size < 4096 -> {
                val v = (1 shl 2) or (size shl 4)
                out.write(v)
                out.write(v ushr 8)
            }
            else -> {
                val v = (3 shl 2) or (size shl 4)
                out.write(v)
                out.write(v ushr 8)
                out.write(v ushr 16)
            }
        }
    }

    private fun hash(raw: ByteArray, at: Int): Int {
        val v = (raw[at].toInt() and 0xFF) or ((raw[at + 1].toInt() and 0xFF) shl 8) or
            ((raw[at + 2].toInt() and 0xFF) shl 16) or ((raw[at + 3].toInt() and 0xFF) shl 24)
        return (v * PRIME) ushr (32 - HASH_LOG)
    }

    private fun header(out: ByteWriter, h: Int) {
        out.write(h)
        out.write(h ushr 8)
        out.write(h ushr 16)
    }

    /** A block's sequences: each the literals before a match, the match's offset back, and its length. */
    private class Sequences {
        private var lits = IntArray(INITIAL)
        private var offsets = IntArray(INITIAL)
        private var lengths = IntArray(INITIAL)
        var count = 0
            private set

        fun add(literals: Int, offset: Int, length: Int) {
            if (count == lits.size) {
                lits = lits.copyOf(2 * count)
                offsets = offsets.copyOf(2 * count)
                lengths = lengths.copyOf(2 * count)
            }
            lits[count] = literals
            offsets[count] = offset
            lengths[count] = length
            count++
        }

        /** The Sequences_Section: the count, predefined tables for all three codes, and the bitstream. */
        fun write(out: ByteWriter) {
            val n = count
            when {
                n < 128 -> out.write(n)
                n < 0x7F00 -> {
                    out.write((n ushr 8) + 0x80)
                    out.write(n)
                }
                else -> {
                    out.write(0xFF)
                    out.write(n - 0x7F00)
                    out.write((n - 0x7F00) ushr 8)
                }
            }
            out.write(0) // Predefined_Mode for literal lengths, offsets and match lengths
            val llCodes = IntArray(n) { llCode(lits[it]) }
            val mlBases = IntArray(n) { lengths[it] - MIN_MATCH_CODED }
            val mlCodes = IntArray(n) { mlCode(mlBases[it]) }
            // An offset is coded as offset + 3: the values 1 to 3 repeat earlier offsets, which these never do.
            val offBases = IntArray(n) { offsets[it] + 3 }
            val ofCodes = IntArray(n) { highBit(offBases[it]) }
            val bits = BitWriter()
            val l = n - 1
            val ml = FseState(ML_TABLE, mlCodes[l])
            val of = FseState(OF_TABLE, ofCodes[l])
            val ll = FseState(LL_TABLE, llCodes[l])
            bits.add(lits[l], LL_BITS[llCodes[l]])
            bits.add(mlBases[l], ML_BITS[mlCodes[l]])
            bits.add(offBases[l], ofCodes[l])
            for (i in n - 2 downTo 0) {
                of.encode(bits, ofCodes[i])
                ml.encode(bits, mlCodes[i])
                ll.encode(bits, llCodes[i])
                bits.add(lits[i], LL_BITS[llCodes[i]])
                bits.add(mlBases[i], ML_BITS[mlCodes[i]])
                bits.add(offBases[i], ofCodes[i])
            }
            ml.flush(bits)
            of.flush(bits)
            ll.flush(bits)
            bits.close(out)
        }

        private companion object {
            const val INITIAL = 64
        }
    }

    /** Bits written low first, read back from the end: the stream FSE codes in. */
    private class BitWriter {
        private val out = ByteWriter()
        private var container = 0L
        private var count = 0

        fun add(value: Int, bits: Int) {
            if (bits == 0) return
            container = container or ((value.toLong() and ((1L shl bits) - 1)) shl count)
            count += bits
            while (count >= 8) {
                out.write(container.toInt())
                container = container ushr 8
                count -= 8
            }
        }

        /** The stream, closed with its end mark (a 1 bit), the last byte padded. */
        fun close(to: ByteWriter) {
            add(1, 1)
            if (count > 0) out.write(container.toInt())
            to.write(out)
        }
    }

    /** An FSE code table, from a normalised distribution of [tableLog] (-1 for a symbol less likely than one cell). */
    private class FseTable(norm: IntArray, val tableLog: Int) {
        val nextState: IntArray
        val deltaNbBits = IntArray(norm.size)
        val deltaFindState = IntArray(norm.size)

        init {
            val size = 1 shl tableLog
            val mask = size - 1
            val symbols = IntArray(size)
            val cumulative = IntArray(norm.size + 1)
            var high = size - 1
            for (s in norm.indices) {
                if (norm[s] == -1) {
                    cumulative[s + 1] = cumulative[s] + 1
                    symbols[high--] = s
                } else {
                    cumulative[s + 1] = cumulative[s] + norm[s]
                }
            }
            val step = (size ushr 1) + (size ushr 3) + 3
            var position = 0
            for (s in norm.indices) {
                repeat(maxOf(norm[s], 0)) {
                    symbols[position] = s
                    do position = (position + step) and mask while (position > high)
                }
            }
            nextState = IntArray(size)
            for (u in 0 until size) nextState[cumulative[symbols[u]]++] = size + u
            var total = 0
            for (s in norm.indices) {
                when (val count = norm[s]) {
                    0 -> deltaNbBits[s] = ((tableLog + 1) shl 16) - size
                    -1, 1 -> {
                        deltaNbBits[s] = (tableLog shl 16) - size
                        deltaFindState[s] = total - 1
                        total++
                    }
                    else -> {
                        val maxBitsOut = tableLog - highBit(count - 1)
                        deltaNbBits[s] = (maxBitsOut shl 16) - (count shl maxBitsOut)
                        deltaFindState[s] = total - count
                        total += count
                    }
                }
            }
        }
    }

    /** An FSE encoder's state, begun with the last symbol coded (the first the reader reads). */
    private class FseState(private val table: FseTable, symbol: Int) {
        private var value: Int

        init {
            val nbBitsOut = (table.deltaNbBits[symbol] + (1 shl 15)) ushr 16
            val start = (nbBitsOut shl 16) - table.deltaNbBits[symbol]
            value = table.nextState[(start ushr nbBitsOut) + table.deltaFindState[symbol]]
        }

        fun encode(bits: BitWriter, symbol: Int) {
            val nbBitsOut = (value + table.deltaNbBits[symbol]) ushr 16
            bits.add(value, nbBitsOut)
            value = table.nextState[(value ushr nbBitsOut) + table.deltaFindState[symbol]]
        }

        fun flush(bits: BitWriter) = bits.add(value, table.tableLog)
    }

    private fun highBit(v: Int) = 31 - v.countLeadingZeroBits()

    private fun llCode(literals: Int) = if (literals < 64) LL_CODE[literals] else highBit(literals) + 19

    private fun mlCode(base: Int) = if (base < 128) ML_CODE[base] else highBit(base) + 36

    private val MAGIC = byteArrayOf(0x28, 0xB5.toByte(), 0x2F, 0xFD.toByte())

    // The magic number, a frame header descriptor of 0 (no content size, not a single segment, no checksum, no
    // dictionary) and a window of 2^(10 + 9) bytes.
    private val FRAME_HEADER = MAGIC + byteArrayOf(0, ((19 - 10) shl 3).toByte())
    private const val BLOCK = 1 shl 17
    private const val HEADER = 3
    private const val RAW = 0
    private const val RLE = 1
    private const val COMPRESSED = 2
    private const val MIN_MATCH = 4
    private const val MIN_MATCH_CODED = 3
    private const val HASH_LOG = 16
    private const val PRIME = -1640531535 // 2654435761, Knuth's multiplicative hash

    // The predefined distributions (RFC 8878, 3.1.1.3.2.2) and each code's baseline bits.
    private val LL_TABLE = FseTable(
        intArrayOf(4, 3, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 2, 2, 3, 2, 1, 1, 1, 1, 1, -1, -1, -1, -1),
        6,
    )
    private val ML_TABLE = FseTable(
        intArrayOf(
            1, 4, 3, 2, 2, 2, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1,
            1, 1, 1, 1, 1, 1, 1, -1, -1, -1, -1, -1, -1, -1,
        ),
        6,
    )
    private val OF_TABLE = FseTable(
        intArrayOf(1, 1, 1, 1, 1, 1, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, -1, -1, -1, -1, -1),
        5,
    )
    private val LL_BITS = IntArray(16) + intArrayOf(1, 1, 1, 1, 2, 2, 3, 3, 4, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16)
    private val ML_BITS = IntArray(32) + intArrayOf(1, 1, 1, 1, 2, 2, 3, 3, 4, 4, 5, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16)
    private val LL_CODE = IntArray(64) {
        when {
            it < 16 -> it
            it < 24 -> 16 + (it - 16) / 2
            it < 32 -> 20 + (it - 24) / 4
            it < 48 -> 22 + (it - 32) / 8
            else -> 24
        }
    }
    private val ML_CODE = IntArray(128) {
        when {
            it < 32 -> it
            it < 40 -> 32 + (it - 32) / 2
            it < 48 -> 36 + (it - 40) / 4
            it < 64 -> 38 + (it - 48) / 8
            it < 96 -> 40 + (it - 64) / 16
            else -> 42
        }
    }
}
