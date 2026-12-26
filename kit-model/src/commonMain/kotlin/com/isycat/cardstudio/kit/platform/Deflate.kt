@file:Suppress("MagicNumber") // RFC 1951's tables and bit widths.

package com.isycat.cardstudio.kit.platform

/**
 * Raw deflate (RFC 1951), the same on every platform, for what has to be small and read back anywhere: card links
 * and the plugins' bundles of files ([com.isycat.cardstudio.kit.io.Basics]). [compress] writes one block, its repeats found by hashing, with the
 * fixed Huffman codes or codes made for it, whichever is shorter; [decompress] reads any deflate stream, as zlib and the
 * browsers write them too.
 */
object Deflate {
    private const val WINDOW = 32_768
    private const val MIN_MATCH = 3
    private const val MAX_MATCH = 258
    private const val CHAIN = 128

    private val LENGTH_BASE =
        intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
    private val LENGTH_EXTRA = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
    private val DISTANCE_BASE =
        intArrayOf(
            1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145,
            8193, 12289, 16385, 24577,
        )
    private val DISTANCE_EXTRA =
        intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)
    private val CODE_LENGTH_ORDER = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)

    /** [data] as raw deflate: one block, with the fixed codes or codes of its own, whichever is shorter. */
    fun compress(data: ByteArray): ByteArray {
        val tokens = tokens(data)
        val fixed = BitWriter().also { writeBlock(it, tokens, Codes.FIXED) }
        val own = BitWriter().also { writeBlock(it, tokens, Codes.of(tokens)) }
        return (if (own.size < fixed.size) own else fixed).finish()
    }

    /** What the raw deflate [data] holds. Fails on anything that isn't deflate. */
    fun decompress(data: ByteArray): ByteArray = Inflater(data).run()

    private fun hash(data: ByteArray, at: Int): Int =
        ((data[at].toInt() and 0xff) shl 10 xor (data[at + 1].toInt() and 0xff shl 5) xor (data[at + 2].toInt() and 0xff)) and 0x7fff

    private fun remember(data: ByteArray, at: Int, head: IntArray, previous: IntArray) {
        if (at + MIN_MATCH > data.size) return
        val h = hash(data, at)
        previous[at] = head[h]
        head[h] = at
    }

    private fun longestMatch(data: ByteArray, at: Int, head: IntArray, previous: IntArray): Pair<Int, Int> {
        if (at + MIN_MATCH > data.size) return 0 to 0
        var candidate = head[hash(data, at)]
        var best = 0
        var bestDistance = 0
        var tries = CHAIN
        val limit = minOf(MAX_MATCH, data.size - at)
        while (candidate >= 0 && at - candidate <= WINDOW && tries-- > 0) {
            var length = 0
            while (length < limit && data[candidate + length] == data[at + length]) length++
            if (length > best) {
                best = length
                bestDistance = at - candidate
                if (length == limit) break
            }
            candidate = previous[candidate]
        }
        return best to bestDistance
    }

    /** [data] as literals and repeats: a literal is its byte (0..255); a repeat, its length and distance as [repeat]. */
    private fun tokens(data: ByteArray): IntArray {
        val tokens = ArrayList<Int>(data.size)
        val head = IntArray(1 shl 15) { -1 }
        val previous = IntArray(data.size)
        var at = 0
        while (at < data.size) {
            val (length, distance) = longestMatch(data, at, head, previous)
            if (length >= MIN_MATCH) {
                tokens += repeat(length, distance)
                repeat(length) { remember(data, at + it, head, previous) }
                at += length
            } else {
                tokens += data[at].toInt() and 0xff
                remember(data, at, head, previous)
                at++
            }
        }
        return tokens.toIntArray()
    }

    // A repeat as a token: its length above the byte values, its distance in the bits above.
    private fun repeat(length: Int, distance: Int) = (distance shl 10) or (length + 256)

    private fun lengthCode(length: Int) = LENGTH_BASE.indexOfLast { it <= length }

    private fun distanceCode(distance: Int) = DISTANCE_BASE.indexOfLast { it <= distance }

    /** A block's literal/length and distance codes: each symbol's code and its length in bits. */
    private class Codes(val literalLengths: IntArray, val distanceLengths: IntArray) {
        val literals = canonical(literalLengths)
        val distances = canonical(distanceLengths)

        companion object {
            val FIXED = Codes(
                IntArray(288) {
                    if (it < 144) {
                        8
                    } else if (it < 256) {
                        9
                    } else if (it < 280) {
                        7
                    } else {
                        8
                    }
                },
                IntArray(30) { 5 },
            )

            /** Codes made for [tokens], their commonest symbols the shortest. */
            fun of(tokens: IntArray): Codes {
                val literals = IntArray(286)
                val distances = IntArray(30)
                tokens.forEach { token ->
                    if (token < 256) {
                        literals[token]++
                    } else {
                        literals[257 + lengthCode((token and 0x3ff) - 256)]++
                        distances[distanceCode(token shr 10)]++
                    }
                }
                literals[256]++
                if (distances.all { it == 0 }) distances[0] = 1
                return Codes(codeLengths(literals, 15), codeLengths(distances, 15))
            }
        }
    }

    private fun writeBlock(out: BitWriter, tokens: IntArray, codes: Codes) {
        out.bits(1, 1) // The last block…
        if (codes === Codes.FIXED) out.bits(1, 2) else writeCodes(out, codes) // …with the fixed codes, or its own.
        tokens.forEach { token ->
            if (token < 256) {
                out.huffman(codes.literals[token], codes.literalLengths[token])
            } else {
                val length = (token and 0x3ff) - 256
                val lengthCode = lengthCode(length)
                out.huffman(codes.literals[257 + lengthCode], codes.literalLengths[257 + lengthCode])
                out.bits(length - LENGTH_BASE[lengthCode], LENGTH_EXTRA[lengthCode])
                val distance = token shr 10
                val distanceCode = distanceCode(distance)
                out.huffman(codes.distances[distanceCode], codes.distanceLengths[distanceCode])
                out.bits(distance - DISTANCE_BASE[distanceCode], DISTANCE_EXTRA[distanceCode])
            }
        }
        out.huffman(codes.literals[256], codes.literalLengths[256])
    }

    // A block's own codes, as deflate describes them: their lengths, run-length coded with codes of their own.
    private fun writeCodes(out: BitWriter, codes: Codes) {
        val literalCount = maxOf(257, codes.literalLengths.indexOfLast { it > 0 } + 1)
        val distanceCount = maxOf(1, codes.distanceLengths.indexOfLast { it > 0 } + 1)
        val runs = runs(codes.literalLengths.copyOf(literalCount) + codes.distanceLengths.copyOf(distanceCount))
        val runCounts = IntArray(19).also { counts -> runs.forEach { counts[it.first]++ } }
        val runLengths = codeLengths(runCounts, 7)
        val runCodes = canonical(runLengths)
        val runCodeCount = maxOf(4, CODE_LENGTH_ORDER.indexOfLast { runLengths[it] > 0 } + 1)
        out.bits(2, 2)
        out.bits(literalCount - 257, 5)
        out.bits(distanceCount - 1, 5)
        out.bits(runCodeCount - 4, 4)
        for (i in 0 until runCodeCount) out.bits(runLengths[CODE_LENGTH_ORDER[i]], 3)
        runs.forEach { (symbol, extra) ->
            out.huffman(runCodes[symbol], runLengths[symbol])
            when (symbol) {
                16 -> out.bits(extra, 2)
                17 -> out.bits(extra, 3)
                18 -> out.bits(extra, 7)
            }
        }
    }

    // Code lengths as deflate run-length codes them: a length (0..15), 16 to repeat the last 3–6 times, 17 and 18 for
    // runs of 3–10 and 11–138 zeros; each with its extra bits.
    private fun runs(lengths: IntArray): List<Pair<Int, Int>> {
        val runs = ArrayList<Pair<Int, Int>>()
        var i = 0
        while (i < lengths.size) {
            val length = lengths[i]
            var run = 1
            while (i + run < lengths.size && lengths[i + run] == length) run++
            i += run
            if (length == 0) {
                while (run >= 11) {
                    val take = minOf(run, 138)
                    runs += 18 to take - 11
                    run -= take
                }
                if (run >= 3) runs += 17 to run - 3 else repeat(run) { runs += 0 to 0 }
            } else {
                runs += length to 0
                run--
                while (run >= 3) {
                    val take = minOf(run, 6)
                    runs += 16 to take - 3
                    run -= take
                }
                repeat(run) { runs += length to 0 }
            }
        }
        return runs
    }

    /** Huffman code lengths for symbols seen [counts] times, none longer than [limit]: flattened until they fit. */
    private fun codeLengths(counts: IntArray, limit: Int): IntArray {
        var weights = counts
        while (true) {
            val lengths = huffmanLengths(weights)
            if ((lengths.maxOrNull() ?: 0) <= limit) return lengths
            weights = IntArray(weights.size) { if (weights[it] == 0) 0 else (weights[it] + 1) / 2 }
        }
    }

    private class Node(val weight: Long, val symbol: Int, val left: Node? = null, val right: Node? = null)

    private fun huffmanLengths(counts: IntArray): IntArray {
        val lengths = IntArray(counts.size)
        val nodes = counts.indices.filter { counts[it] > 0 }.map { Node(counts[it].toLong(), it) }.toMutableList()
        if (nodes.size == 1) lengths[nodes[0].symbol] = 1
        while (nodes.size > 1) {
            nodes.sortBy { it.weight }
            val a = nodes.removeAt(0)
            val b = nodes.removeAt(0)
            nodes += Node(a.weight + b.weight, -1, a, b)
        }
        fun depth(node: Node?, at: Int) {
            if (node == null) return
            if (node.symbol >= 0) lengths[node.symbol] = at
            depth(node.left, at + 1)
            depth(node.right, at + 1)
        }
        if (nodes.size == 1 && nodes[0].symbol < 0) depth(nodes[0], 0)
        return lengths
    }

    /** The canonical codes for code [lengths] (RFC 1951, 3.2.2). */
    private fun canonical(lengths: IntArray): IntArray {
        val counts = IntArray(16)
        lengths.forEach { if (it > 0) counts[it]++ }
        val next = IntArray(16)
        var code = 0
        for (bits in 1..15) {
            code = (code + counts[bits - 1]) shl 1
            next[bits] = code
        }
        return IntArray(lengths.size) { if (lengths[it] == 0) 0 else next[lengths[it]]++ }
    }

    /** Bits as deflate packs them: from each byte's lowest bit up. */
    private class BitWriter {
        private val bytes = ArrayList<Byte>()
        private var current = 0
        private var count = 0

        fun bits(value: Int, width: Int) {
            for (i in 0 until width) {
                current = current or ((value shr i and 1) shl count)
                if (++count == 8) {
                    bytes += current.toByte()
                    current = 0
                    count = 0
                }
            }
        }

        // A Huffman code goes in from its highest bit.
        fun huffman(code: Int, width: Int) {
            for (i in width - 1 downTo 0) bits(code shr i and 1, 1)
        }

        /** Its length so far, in bits. */
        val size: Int get() = bytes.size * 8 + count

        fun finish(): ByteArray {
            if (count > 0) bytes += current.toByte()
            return bytes.toByteArray()
        }
    }

    /** A canonical Huffman code, as deflate describes one by its codes' lengths. */
    private class Huffman(lengths: IntArray) {
        val counts = IntArray(16)
        val symbols = IntArray(lengths.size)

        init {
            lengths.forEach { counts[it]++ }
            counts[0] = 0
            val offsets = IntArray(16)
            for (i in 1 until 15) offsets[i + 1] = offsets[i] + counts[i]
            lengths.forEachIndexed { symbol, length -> if (length != 0) symbols[offsets[length]++] = symbol }
        }
    }

    private class Inflater(private val data: ByteArray) {
        private val out = ArrayList<Byte>(data.size * 4)
        private var at = 0
        private var bitBuffer = 0
        private var bitCount = 0

        fun run(): ByteArray {
            do {
                val last = bits(1) == 1
                when (bits(2)) {
                    0 -> stored()
                    1 -> codes(FIXED_LITERALS, FIXED_DISTANCES)
                    2 -> dynamic()
                    else -> error("Not deflate: a block of an unknown type")
                }
            } while (!last)
            return out.toByteArray()
        }

        private fun bits(width: Int): Int {
            while (bitCount < width) {
                check(at < data.size) { "Not deflate: it ends too soon" }
                bitBuffer = bitBuffer or ((data[at++].toInt() and 0xff) shl bitCount)
                bitCount += 8
            }
            val value = bitBuffer and ((1 shl width) - 1)
            bitBuffer = bitBuffer ushr width
            bitCount -= width
            return value
        }

        private fun stored() {
            bitBuffer = 0
            bitCount = 0
            check(at + 4 <= data.size) { "Not deflate: it ends too soon" }
            val length = (data[at].toInt() and 0xff) or ((data[at + 1].toInt() and 0xff) shl 8)
            at += 4
            check(at + length <= data.size) { "Not deflate: it ends too soon" }
            repeat(length) { out += data[at++] }
        }

        private fun decode(code: Huffman): Int {
            var first = 0
            var index = 0
            var value = 0
            for (length in 1..15) {
                value = value or bits(1)
                val count = code.counts[length]
                if (value - first < count) return code.symbols[index + value - first]
                index += count
                first = (first + count) shl 1
                value = value shl 1
            }
            error("Not deflate: a code that isn't one")
        }

        private fun codes(literals: Huffman, distances: Huffman) {
            while (true) {
                val symbol = decode(literals)
                when {
                    symbol < 256 -> out += symbol.toByte()
                    symbol == 256 -> return
                    else -> {
                        val lengthCode = symbol - 257
                        check(lengthCode < 29) { "Not deflate: a length that isn't one" }
                        val length = LENGTH_BASE[lengthCode] + bits(LENGTH_EXTRA[lengthCode])
                        val distanceCode = decode(distances)
                        check(distanceCode < 30) { "Not deflate: a distance that isn't one" }
                        val distance = DISTANCE_BASE[distanceCode] + bits(DISTANCE_EXTRA[distanceCode])
                        check(distance <= out.size) { "Not deflate: a repeat from before the start" }
                        val from = out.size - distance
                        repeat(length) { out += out[from + it] }
                    }
                }
            }
        }

        private fun dynamic() {
            val literalCount = bits(5) + 257
            val distanceCount = bits(5) + 1
            val codeLengthCount = bits(4) + 4
            val codeLengths = IntArray(19)
            for (i in 0 until codeLengthCount) codeLengths[CODE_LENGTH_ORDER[i]] = bits(3)
            val lengthCode = Huffman(codeLengths)
            val lengths = IntArray(literalCount + distanceCount)
            var i = 0
            while (i < lengths.size) {
                when (val symbol = decode(lengthCode)) {
                    in 0..15 -> lengths[i++] = symbol
                    16 -> {
                        check(i > 0) { "Not deflate: a repeat of nothing" }
                        val previous = lengths[i - 1]
                        repeat(3 + bits(2)) { lengths[i++] = previous }
                    }
                    17 -> i += 3 + bits(3)
                    else -> i += 11 + bits(7)
                }
            }
            codes(Huffman(lengths.copyOfRange(0, literalCount)), Huffman(lengths.copyOfRange(literalCount, lengths.size)))
        }

        private companion object {
            val FIXED_LITERALS = Huffman(
                IntArray(288) {
                    if (it < 144) {
                        8
                    } else if (it < 256) {
                        9
                    } else if (it < 280) {
                        7
                    } else {
                        8
                    }
                },
            )
            val FIXED_DISTANCES = Huffman(IntArray(30) { 5 })
        }
    }
}
