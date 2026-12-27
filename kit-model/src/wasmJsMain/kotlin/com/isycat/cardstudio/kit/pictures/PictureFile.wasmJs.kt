@file:OptIn(ExperimentalWasmJsInterop::class, UnsafeWasmMemoryApi::class)
@file:Suppress("UnusedParameter") // The JavaScript reads them.

package com.isycat.cardstudio.kit.pictures

import org.khronos.webgl.Int8Array
import kotlin.wasm.unsafe.UnsafeWasmMemoryApi
import kotlin.wasm.unsafe.wasmMemory
import kotlin.wasm.unsafe.withScopedMemoryAllocator

actual class PictureFile private constructor(private var copied: ByteArray?, private var fetched: Int8Array?) {
    actual constructor(bytes: ByteArray) : this(bytes, null)

    /** A file the browser fetched. */
    constructor(fetched: Int8Array) : this(null, fetched)

    actual val bytes: ByteArray get() = copied ?: bytesOf(fetched!!).also { copied = it }

    /** The first [size] bytes, or all of a shorter file. */
    internal fun start(size: Int): ByteArray =
        copied?.let { if (it.size <= size) it else it.copyOf(size) } ?: bytesOf(fetched!!.subarray(0, minOf(size, fetched!!.length)))

    /** The bytes for JavaScript. They're the file's own, so they mustn't be handed over for good. */
    internal val js: Int8Array get() = fetched ?: jsBytesOf(copied!!).also { fetched = it }
}

// [size] of [bytes] from [from] on, copied into a new JS Int8Array: all at once out of the module's memory, not one call a
// byte.
internal fun jsBytesOf(bytes: ByteArray, from: Int = 0, size: Int = bytes.size): Int8Array = withScopedMemoryAllocator { memory ->
    val at = memory.allocate(size.coerceAtLeast(1))
    for (i in 0 until size) (at + i).storeByte(bytes[from + i])
    copyOutOfMemory(wasmMemory, at.address.toInt(), size)
}

private fun copyOutOfMemory(memory: JsAny, at: Int, size: Int): Int8Array = js("new Int8Array(memory.buffer, at, size).slice()")

// [array] copied into Kotlin: all at once into the module's memory, then into the array.
internal fun bytesOf(array: Int8Array): ByteArray = withScopedMemoryAllocator { memory ->
    val at = memory.allocate(array.length.coerceAtLeast(1))
    copyIntoMemory(wasmMemory, array, at.address.toInt())
    ByteArray(array.length) { (at + it).loadByte() }
}

private fun copyIntoMemory(memory: JsAny, array: Int8Array, at: Int): Unit =
    js("{ new Int8Array(memory.buffer, at, array.length).set(array); }")
