package com.isycat.cardstudio.kit.io

import toolkit.files.Disk
import toolkit.files.FileKind
import toolkit.files.FilePath
import toolkit.files.userHome

actual val settingsFolder: FilePath? by lazy { userHome()?.resolve(".cardstudio") }

actual fun fileInside(folder: FilePath, path: String): ByteArray? {
    val file = folder.resolve(path)
    if (Disk.kind(file) != FileKind.FILE) return null
    return file.takeIf { Disk.realPath(it).startsWith(Disk.realPath(folder)) }?.let(Disk::read)
}

actual fun writeFile(file: FilePath, bytes: ByteArray) = Disk.write(file, bytes)
