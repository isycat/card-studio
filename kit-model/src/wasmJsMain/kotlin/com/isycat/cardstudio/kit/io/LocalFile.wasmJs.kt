package com.isycat.cardstudio.kit.io

/**
 * A file in the browser: one the user picked, whose [bytes] came with it, or one to save, which [save] hands to the
 * browser (to download) when it's written. It has no folder.
 */
actual class LocalFile(val fileName: String, private var bytes: ByteArray? = null, private val save: ((ByteArray) -> Unit)? = null) {
    internal fun read(): ByteArray = checkNotNull(bytes) { "$fileName has nothing to read" }

    internal fun write(array: ByteArray) {
        val saving = checkNotNull(save) { "$fileName can't be written here" }
        bytes = array
        saving(array)
    }

    internal val readable: Boolean get() = bytes != null

    override fun toString(): String = fileName
}

actual val LocalFile.name: String get() = fileName

actual val LocalFile.nameWithoutExtension: String get() = fileName.substringBeforeLast(".")

actual val LocalFile.path: String get() = fileName

actual val LocalFile.parentFile: LocalFile? get() = null

actual val LocalFile.isFile: Boolean get() = readable

actual val LocalFile.isDirectory: Boolean get() = false

actual val LocalFile.absoluteFile: LocalFile get() = this

actual val LocalFile.absolutePath: String get() = fileName

actual val LocalFile.hasWholePath: Boolean get() = false

actual fun LocalFile.readBytes(): ByteArray = read()

actual fun LocalFile.readText(): String = read().decodeToString()

actual fun LocalFile.writeBytes(array: ByteArray) = write(array)

actual fun LocalFile.writeText(text: String) = write(text.encodeToByteArray())

actual fun LocalFile.mkdirs(): Boolean = false

actual fun writeThroughTemp(file: LocalFile, bytes: ByteArray) = file.write(bytes)
