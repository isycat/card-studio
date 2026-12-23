@file:Suppress("MagicNumber") // The format's type codes, sizes and offsets, as its layout gives them.

package com.isycat.cardstudio.layered.afphoto

import com.isycat.cardstudio.layered.ByteWriter
import com.isycat.cardstudio.layered.hex2
import com.isycat.cardstudio.layered.identityMap
import com.isycat.cardstudio.layered.identitySet
import com.isycat.cardstudio.layered.latin1
import com.isycat.cardstudio.layered.leInt
import com.isycat.cardstudio.layered.leShort

/**
 * One field of an object: its type [code] (0x80 set for an array), its four-character [tag] (null in a positional
 * object) and its value. A value is one of:
 *  - [Raw]: anything that isn't an object, kept as the bytes the stream holds after the tag, so it writes back exactly;
 *  - [Obj] or null: an object (0x30 positional, 0x31 shared, 0x32 inline);
 *  - [ObjArray]: an array of objects.
 */
internal class Field(val code: Int, val tag: String?, var value: Any?)

/** A value kept as its own bytes. [Raw.Companion] makes them, and [Fields] reads them, by type. */
internal class Raw(val bytes: ByteArray)

/** An array of objects; [meta] is an inline array's class and version, written even when it's empty. */
internal class ObjArray(val items: MutableList<Obj?>, val meta: Pair<String, Int>? = null)

/** The name of another archive entry (0x33). */
internal data class EntryName(val name: String, val tag: String)

/**
 * An object: [kind] "root", "shared" (defined once, then linked: the same [Obj] wherever it's used), "inline" (its class
 * and version written with it) or "pos" (untagged fields).
 */
internal class Obj(val kind: String, var cls: String? = null, var ver: Int = 0, var fields: MutableList<Field> = mutableListOf()) {
    fun field(tag: String): Field? = fields.firstOrNull { it.tag == tag }

    fun get(tag: String): Any? = field(tag)?.value

    fun child(tag: String): Obj? = get(tag) as? Obj

    fun objects(tag: String): MutableList<Obj?> = (get(tag) as? ObjArray)?.items ?: mutableListOf()

    /** Replaces a field's value; a field is never invented. */
    fun set(tag: String, value: Any?) {
        (field(tag) ?: throw AfphotoFormatException("$cls has no $tag")).value = value
    }

    /** Replaces a field's value with [value] in the field's own type. */
    fun setValue(tag: String, value: Any) {
        val field = field(tag) ?: throw AfphotoFormatException("$cls has no $tag")
        field.value = Fields.encode(field.code, value)
    }

    fun remove(tag: String) {
        fields.removeAll { it.tag == tag }
    }

    override fun toString() = "<$kind $cls>"
}

/** A class description: its version, its parent class, and the description's own fields. */
internal class ClassDesc(val ver: Int, val parent: String?, val fields: MutableList<Field>)

/**
 * A parsed object stream (doc.dat): 00 FF 4B 53, u16 version, the root's class and version, u32 (26), then fields up
 * to a 0 byte. Each field is a type byte, a tag (four characters stored reversed) and a value. A shared object is
 * defined once with a key (numbered in stream order) and linked after; the first object of a class describes the class
 * and its parents up to one already described. Links are resolved, so the tree can be edited freely: keys and class
 * descriptions are made again, in stream order, when it's written.
 */
internal class ObjectStream(
    val root: Obj,
    val classes: MutableMap<String, ClassDesc>,
    val version: Int,
    val extra: Int,
    val trailing: ByteArray,
) {
    fun toByteArray(): ByteArray {
        val writer = Writer()
        val out = writer.out
        out.write(MAGIC)
        writer.u16(version)
        writer.tag(root.cls!!)
        writer.u16(root.ver)
        if (version == 2) writer.u32(extra)
        writer.fields(root.fields, true)
        out.write(trailing)
        return out.toByteArray()
    }

    /** Every object under [start], each once, in stream order (a shared one where it's defined). */
    fun objects(start: Obj = root): List<Obj> {
        val seen = identitySet<Obj>()
        val stack = ArrayDeque<Obj>().apply { addLast(start) }
        val out = mutableListOf<Obj>()
        while (stack.isNotEmpty()) {
            val o = stack.removeLast()
            if (!seen.add(o)) continue
            out += o
            val kids = o.fields.flatMap { children(it.value) }
            kids.asReversed().forEach { stack.addLast(it) }
        }
        return out
    }

    /** A class and its ancestors. */
    fun chain(cls: String?): List<String> {
        val out = mutableListOf<String>()
        var c = cls
        while (c != null) {
            out += c
            c = classes[c]?.parent
        }
        return out
    }

    private inner class Writer {
        val out = ByteWriter()
        private val keys = identityMap<Obj, Int>()
        private val described = mutableSetOf<String>()

        fun u16(v: Int) {
            out.write(v)
            out.write(v ushr 8)
        }

        fun u32(v: Int) = repeat(4) { out.write(v ushr (8 * it)) }

        fun tag(t: String) = out.write(tagBytes(t))

        fun fields(fields: List<Field>, tagged: Boolean) {
            for (f in fields) {
                out.write(f.code)
                if (tagged) tag(f.tag!!)
                when (val v = f.value) {
                    is Raw -> out.write(v.bytes)
                    is ObjArray -> array(f.code and 0x7F, v)
                    else -> obj(f.code, v as Obj?)
                }
            }
            out.write(0)
        }

        private fun obj(code: Int, o: Obj?) {
            when (code) {
                POSITIONAL -> fields(o!!.fields, false)
                SHARED -> shared(o)
                INLINE -> inline(o, true)
                else -> throw AfphotoFormatException("An object in a field of type ${hex2(code)}")
            }
        }

        private fun array(code: Int, v: ObjArray) {
            u32(v.items.size)
            when (code) {
                POSITIONAL -> v.items.forEach { fields(it!!.fields, false) }
                SHARED -> v.items.forEach { shared(it) }
                INLINE -> {
                    val (cls, ver) = v.meta ?: throw AfphotoFormatException("An inline array without its class")
                    tag(cls)
                    u16(ver)
                    v.items.forEach { inline(it, false) }
                }
                else -> throw AfphotoFormatException("An array of objects of type ${hex2(code)}")
            }
        }

        private fun inline(o: Obj?, header: Boolean) {
            if (o == null) {
                out.write(0)
                return
            }
            out.write(1)
            if (header) {
                tag(o.cls!!)
                u16(o.ver)
            }
            fields(o.fields, true)
        }

        private fun shared(o: Obj?) {
            if (o == null) {
                out.write(0)
                return
            }
            keys[o]?.let {
                out.write(2)
                u32(it)
                return
            }
            if (o.kind != "shared") throw AfphotoFormatException("$o written as a shared object")
            val key = keys.size
            keys[o] = key
            out.write(1)
            u32(key)
            var t: String? = o.cls
            while (t != null && t !in described) {
                val desc = classes[t] ?: throw AfphotoFormatException("Class $t isn't described")
                out.write(0)
                tag(t)
                u16(desc.ver)
                fields(desc.fields, true)
                described += t
                t = desc.parent
            }
            if (t == null) {
                out.write(2)
            } else {
                out.write(1)
                tag(t)
            }
            fields(o.fields, true)
        }
    }

    companion object {
        val MAGIC = byteArrayOf(0x00, 0xFF.toByte(), 0x4B, 0x53)
        const val POSITIONAL = 0x30
        const val SHARED = 0x31
        const val INLINE = 0x32

        fun parse(data: ByteArray): ObjectStream = Parser(data).parse()

        /** A deep copy of [o]; the objects in [keep] are linked, not copied (shared resources). */
        fun clone(o: Obj, keep: Collection<Obj> = emptyList()): Obj {
            val memo = identityMap<Obj, Obj>()
            keep.forEach { memo[it] = it }
            fun copy(v: Any?): Any? = when (v) {
                is Obj -> memo[v] ?: Obj(v.kind, v.cls, v.ver).also { n ->
                    memo[v] = n
                    n.fields = v.fields.mapTo(mutableListOf()) { Field(it.code, it.tag, copy(it.value)) }
                }
                is ObjArray -> ObjArray(v.items.mapTo(mutableListOf()) { copy(it) as Obj? }, v.meta)
                else -> v // Raw and null: never changed in place
            }
            return copy(o) as Obj
        }

        fun children(v: Any?): List<Obj> = when (v) {
            is Obj -> listOf(v)
            is ObjArray -> v.items.filterNotNull()
            else -> emptyList()
        }

        fun tagBytes(t: String): ByteArray = latin1(t).reversedArray()
    }
}

private class Parser(private val bytes: ByteArray) {
    private val defs = mutableMapOf<Int, Obj>()
    private val classes = linkedMapOf<String, ClassDesc>()
    private var p = 0

    fun parse(): ObjectStream {
        if (!bytes.copyOfRange(0, 4).contentEquals(ObjectStream.MAGIC)) throw AfphotoFormatException("Stream signature")
        val version = u16(4)
        if (version > 2) throw AfphotoFormatException("Stream version $version")
        val rootClass = tag(6)
        val rootVer = u16(10)
        p = 12
        var extra = 0
        if (version == 2) {
            extra = bytes.leInt(12)
            p = 16
        }
        val root = Obj("root", rootClass, rootVer)
        root.fields = fields(true)
        return ObjectStream(root, classes, version, extra, bytes.copyOfRange(p, bytes.size))
    }

    private fun u16(at: Int) = bytes.leShort(at).toInt() and 0xFFFF

    private fun u8(at: Int) = bytes[at].toInt() and 0xFF

    private fun tag(at: Int) = bytes.copyOfRange(at, at + 4).reversedArray().latin1(0, 4)

    private fun fields(tagged: Boolean): MutableList<Field> {
        val out = mutableListOf<Field>()
        while (true) {
            val t = u8(p++)
            val code = t and 0x7F
            if (code == 0) return out
            var tag: String? = null
            if (tagged) {
                tag = tag(p)
                p += 4
            }
            out += Field(t, tag, if (t and 0x80 != 0) array(code) else scalar(code))
        }
    }

    private fun raw(from: Int): Raw = Raw(bytes.copyOfRange(from, p))

    private fun scalar(code: Int): Any? = when (code) {
        ObjectStream.POSITIONAL -> Obj("pos", fields = fields(false))
        ObjectStream.SHARED -> shared()
        ObjectStream.INLINE -> inline(null)
        else -> {
            val start = p
            p += Fields.fixedSize(code) ?: variableSize(code)
            raw(start)
        }
    }

    /** The bytes a scalar of a type without a fixed size takes, from its length. */
    private fun variableSize(code: Int): Int = when (code) {
        0x2B, 0x2E, 0x2D -> 4 + bytes.leInt(p)
        0x2C -> 2 + u16(p)
        0x33 -> 8 + bytes.leInt(p + 4)
        0x75 -> 3 + u8(p + 2)
        else -> throw AfphotoFormatException("Unknown field type ${hex2(code)} at $p")
    }

    private fun array(code: Int): Any {
        val n = bytes.leInt(p)
        return when (code) {
            ObjectStream.POSITIONAL -> {
                p += 4
                ObjArray(MutableList(n) { Obj("pos", fields = fields(false)) })
            }
            ObjectStream.SHARED -> {
                p += 4
                ObjArray(MutableList(n) { shared() })
            }
            ObjectStream.INLINE -> {
                val meta = tag(p + 4) to u16(p + 8)
                p += 10
                ObjArray(MutableList(n) { inline(meta) }, meta)
            }
            else -> {
                val start = p
                p += 4
                p += arraySize(code, n)
                raw(start)
            }
        }
    }

    /** The bytes an array of [n] values of type [code] takes after its count. */
    private fun arraySize(code: Int, n: Int): Int = when (code) {
        0x29 -> (n + 7) / 8
        0x2A -> 2 + 2 * n
        0x2B, 0x2E -> {
            var q = p + 4
            repeat(bytes.leInt(p)) { q += 4 + bytes.leInt(q) }
            q - p
        }
        0x2C -> 2 + n * u16(p)
        else -> n * (Fields.fixedSize(code) ?: throw AfphotoFormatException("Array of type ${hex2(code)} at $p"))
    }

    private fun inline(known: Pair<String, Int>?): Obj? {
        val flag = u8(p++)
        if (flag == 0) return null
        if (flag != 1) throw AfphotoFormatException("Inline object marker $flag at ${p - 1}")
        val (cls, ver) = known ?: (tag(p) to u16(p + 4)).also { p += 6 }
        return Obj("inline", cls, ver).also { it.fields = fields(true) }
    }

    private fun shared(): Obj? {
        val flag = u8(p++)
        if (flag == 0) return null
        val key = bytes.leInt(p)
        p += 4
        if (flag == 2) return link(key)
        formatCheck(flag == 1 && key !in defs) { "Shared object $key marker $flag" }
        val o = Obj("shared")
        defs[key] = o
        o.cls = classChain()
        val desc = classes[o.cls]
        formatCheck(desc != null) { "Object of undescribed class ${o.cls}" }
        o.ver = desc!!.ver
        o.fields = fields(true)
        return o
    }

    private fun link(key: Int): Obj = defs[key] ?: throw AfphotoFormatException("Link to undefined object $key")

    /**
     * The classes a shared object's definition describes (its own, then each parent, up to one described before or a
     * base class), recorded in [classes]. Returns the object's class.
     */
    private fun classChain(): String? {
        val levels = mutableListOf<Triple<String, Int, MutableList<Field>>>()
        var end: String? = null
        var more = true
        while (more) {
            when (val marker = u8(p++)) {
                0 -> {
                    val t = tag(p)
                    val ver = u16(p + 4)
                    p += 6
                    levels += Triple(t, ver, fields(true))
                }
                1 -> {
                    end = tag(p)
                    p += 4
                    more = false
                }
                2 -> more = false
                else -> throw AfphotoFormatException("Class chain marker $marker")
            }
        }
        levels.forEachIndexed { i, (t, ver, fields) ->
            if (t in classes) throw AfphotoFormatException("Class $t described twice")
            classes[t] = ClassDesc(ver, levels.getOrNull(i + 1)?.first ?: end, fields)
        }
        return levels.firstOrNull()?.first ?: end
    }
}
