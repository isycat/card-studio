package com.isycat.cardstudio.layered.afphoto

import com.isycat.cardstudio.layered.hex2
import com.isycat.cardstudio.layered.latin1
import com.isycat.cardstudio.layered.leDouble
import com.isycat.cardstudio.layered.leFloat
import com.isycat.cardstudio.layered.leInt
import com.isycat.cardstudio.layered.leLong
import com.isycat.cardstudio.layered.leShort

/** Reading and writing the values of an object stream's fields by their type code. */
@Suppress("MagicNumber", "CyclomaticComplexMethod", "TooManyFunctions") // The format's type codes and sizes, a branch each.
internal object Fields {
    /** The bytes a scalar of type [code] takes when its size is fixed, or null. */
    fun fixedSize(code: Int): Int? = when (code) {
        0x01, 0x05, 0x29 -> 1
        0x02, 0x06 -> 2
        0x03, 0x07, 0x09, 0x2F, 0x34, 0x2A -> 4
        0x04, 0x08, 0x0A -> 8
        in INT_VECTORS -> 4 * (code - 0x13)
        in FLOAT_VECTORS -> 4 * (code - 0x1D)
        in DOUBLE_VECTORS -> 8 * (code - 0x22)
        in 0x35..0x74 -> code - 0x34
        else -> null
    }

    /**
     * [value] as a scalar of type [code]: an Int or Long for the integer types, a Boolean, a Double for the floating
     * types, an IntArray or DoubleArray for the vectors, a String, an [EntryName], or a ByteArray for a u8 array (0x81).
     */
    fun encode(code: Int, value: Any): Raw {
        val out = LittleEndian()
        when {
            code == 0x81 && value is ByteArray -> out.u32(value.size).bytes(value)
            code == 0x01 || code == 0x05 -> out.u8(number(value).toInt())
            code == 0x02 || code == 0x06 -> out.u16(number(value).toInt())
            code == 0x03 || code == 0x07 || code == 0x2F || code == 0x34 -> out.u32(number(value).toInt())
            code == 0x04 || code == 0x08 -> out.u64(number(value))
            code == 0x09 -> out.u32((value as Number).toFloat().toRawBits())
            code == 0x0A -> out.u64((value as Number).toDouble().toRawBits())
            code == 0x29 -> out.u8(if (value as Boolean) 1 else 0)
            code == 0x2B || code == 0x2E -> out.string32(value as String)
            code == 0x33 -> {
                val entry = value as EntryName
                val name = entry.name.encodeToByteArray()
                out.bytes(ObjectStream.tagBytes(entry.tag)).u32(name.size).bytes(name)
            }
            code in INT_VECTORS -> (value as IntArray).also { check(it.size == code - 0x13) }.forEach { out.u32(it) }
            code in DOUBLE_VECTORS -> (value as DoubleArray).also { check(it.size == code - 0x22) }.forEach { out.u64(it.toRawBits()) }
            else -> throw AfphotoFormatException("Can't write a value of type ${hex2(code)}")
        }
        return Raw(out.toByteArray())
    }

    private fun number(value: Any): Long = when (value) {
        is Int -> value.toLong()
        is Long -> value
        else -> throw AfphotoFormatException("$value isn't a whole number")
    }

    /** An integer or floating scalar of [field], as a Double. */
    fun number(field: Field): Double {
        val raw = field.value as Raw
        val b = raw.bytes
        return when (field.code) {
            0x01 -> (raw.bytes[0].toInt() and 0xFF).toDouble()
            0x05 -> raw.bytes[0].toDouble()
            0x02 -> (b.leShort(0).toInt() and 0xFFFF).toDouble()
            0x06 -> b.leShort(0).toDouble()
            0x03, 0x2F, 0x34 -> (b.leInt(0).toLong() and 0xFFFFFFFFL).toDouble()
            0x07 -> b.leInt(0).toDouble()
            0x04, 0x08 -> b.leLong(0).toDouble()
            0x09 -> b.leFloat(0).toDouble()
            0x0A -> b.leDouble(0)
            0x29 -> raw.bytes[0].toDouble()
            else -> throw AfphotoFormatException("Field ${field.tag} (${hex2(field.code)}) isn't a number")
        }
    }

    fun int(field: Field): Int = number(field).toInt()

    fun string(field: Field): String {
        val raw = field.value as Raw
        val n = raw.bytes.leInt(0)
        return raw.bytes.decodeToString(4, 4 + n)
    }

    /** An enumeration's (id, version). */
    fun enumOf(field: Field): Pair<Int, Int> {
        val b = (field.value as Raw).bytes
        return (b.leShort(0).toInt() and 0xFFFF) to (b.leShort(2).toInt() and 0xFFFF)
    }

    fun entryName(field: Field): EntryName {
        val raw = field.value as Raw
        val tag = raw.bytes.copyOfRange(0, 4).reversedArray().latin1(0, 4)
        val n = raw.bytes.leInt(4)
        return EntryName(raw.bytes.decodeToString(8, 8 + n), tag)
    }

    fun ints(field: Field): IntArray {
        val b = (field.value as Raw).bytes
        return IntArray(field.code - 0x13) { b.leInt(4 * it) }
    }

    fun doubles(field: Field): DoubleArray {
        val b = (field.value as Raw).bytes
        return DoubleArray(field.code - 0x22) { b.leDouble(8 * it) }
    }

    /** A u8 array's (0x81) values. */
    fun u8s(field: Field): ByteArray {
        val raw = field.value as Raw
        val n = raw.bytes.leInt(0)
        return raw.bytes.copyOfRange(4, 4 + n)
    }

    /** Whether an array field holds anything (an absent or null field holds nothing). */
    fun isEmpty(field: Field?): Boolean = when (val v = field?.value) {
        null -> true
        is ObjArray -> v.items.isEmpty()
        is Raw -> field.code and 0x80 != 0 && v.bytes.leInt(0) == 0
        else -> false
    }

    private val INT_VECTORS = 0x15..0x19
    private val FLOAT_VECTORS = 0x1F..0x23
    private val DOUBLE_VECTORS = 0x24..0x28
}

internal fun LittleEndian.string32(s: String) = apply {
    val b = s.encodeToByteArray()
    u32(b.size)
    bytes(b)
}
