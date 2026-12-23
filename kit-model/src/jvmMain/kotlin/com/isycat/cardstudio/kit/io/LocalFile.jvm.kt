@file:Suppress("EXTENSION_SHADOWED_BY_MEMBER") // On the desktop a LocalFile is a File, whose own members answer first.

package com.isycat.cardstudio.kit.io

import java.io.File
import kotlin.io.readBytes as fileBytes
import kotlin.io.readText as fileText
import kotlin.io.writeBytes as writeFileBytes
import kotlin.io.writeText as writeFileText

actual typealias LocalFile = File

actual val LocalFile.name: String get() = getName()

actual val LocalFile.nameWithoutExtension: String get() = getName().substringBeforeLast(".")

actual val LocalFile.path: String get() = getPath()

actual val LocalFile.parentFile: LocalFile? get() = getParentFile()

actual val LocalFile.isFile: Boolean get() = isFile()

actual val LocalFile.isDirectory: Boolean get() = isDirectory()

actual val LocalFile.absoluteFile: LocalFile get() = getAbsoluteFile()

actual val LocalFile.absolutePath: String get() = getAbsolutePath()

actual val LocalFile.hasWholePath: Boolean get() = true

actual fun LocalFile.readBytes(): ByteArray = fileBytes()

actual fun LocalFile.readText(): String = fileText()

actual fun LocalFile.writeBytes(array: ByteArray) = writeFileBytes(array)

actual fun LocalFile.writeText(text: String) = writeFileText(text)

actual fun LocalFile.mkdirs(): Boolean = mkdirs()

actual fun writeThroughTemp(file: LocalFile, bytes: ByteArray) {
    val temp = File(file.absoluteFile.parentFile, ".${file.name}.tmp")
    temp.writeFileBytes(bytes)
    if (!temp.renameTo(file)) {
        temp.copyTo(file, overwrite = true)
        temp.delete()
    }
}
