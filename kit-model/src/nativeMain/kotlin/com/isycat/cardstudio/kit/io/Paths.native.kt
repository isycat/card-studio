package com.isycat.cardstudio.kit.io

import toolkit.files.Disk
import toolkit.files.FilePath
import toolkit.files.shown

actual fun localFile(path: String): LocalFile? = LocalFile(FilePath.of(path))

actual fun localFile(dir: LocalFile, path: String): LocalFile? = LocalFile(dir.at.resolve(path))

actual fun wholePath(file: LocalFile): String = file.absolutePath

actual fun canonicalPath(file: LocalFile): String? = runCatching { Disk.realPath(file.at).shown }.getOrNull()

actual fun isAbsolutePath(path: String): Boolean = FilePath.of(path).isAbsolute
