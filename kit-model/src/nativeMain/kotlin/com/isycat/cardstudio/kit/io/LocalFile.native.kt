package com.isycat.cardstudio.kit.io

import toolkit.files.Disk
import toolkit.files.FileKind
import toolkit.files.FilePath
import toolkit.files.shown

/** A file on the computer, named by its path. */
actual class LocalFile(val at: FilePath) {
    override fun equals(other: Any?): Boolean = other is LocalFile && other.at == at

    override fun hashCode(): Int = at.hashCode()

    /** The path as the system writes it. */
    override fun toString(): String = at.shown
}

actual val LocalFile.name: String get() = at.name

actual val LocalFile.nameWithoutExtension: String get() = at.name.substringBeforeLast(".")

actual val LocalFile.path: String get() = at.shown

actual val LocalFile.parentFile: LocalFile? get() = at.parent?.let(::LocalFile)

actual val LocalFile.isFile: Boolean get() = Disk.kind(at) == FileKind.FILE

actual val LocalFile.isDirectory: Boolean get() = Disk.kind(at) == FileKind.DIRECTORY

actual val LocalFile.absoluteFile: LocalFile get() = LocalFile(Disk.absolute(at))

actual val LocalFile.absolutePath: String get() = Disk.absolute(at).shown

actual val LocalFile.hasWholePath: Boolean get() = true

actual fun LocalFile.readBytes(): ByteArray = Disk.read(at)

actual fun LocalFile.readText(): String = Disk.read(at).decodeToString()

actual fun LocalFile.writeBytes(array: ByteArray) = Disk.write(at, array)

actual fun LocalFile.writeText(text: String) = Disk.write(at, text.encodeToByteArray())

actual fun LocalFile.mkdirs(): Boolean {
    if (isDirectory) return false
    Disk.makeDirectories(at)
    return true
}

// Disk writes every file beside its place and moves it there.
actual fun writeThroughTemp(file: LocalFile, bytes: ByteArray) = Disk.write(file.at, bytes)
