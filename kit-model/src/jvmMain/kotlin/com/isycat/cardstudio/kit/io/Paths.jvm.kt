package com.isycat.cardstudio.kit.io

import java.io.File

actual fun localFile(path: String): LocalFile? = File(path)

actual fun localFile(dir: LocalFile, path: String): LocalFile? = File(dir, path).normalize()

actual fun wholePath(file: LocalFile): String = file.absoluteFile.normalize().path

actual fun canonicalPath(file: LocalFile): String? = runCatching { file.canonicalPath }.getOrNull()

actual fun isAbsolutePath(path: String): Boolean = File(path).isAbsolute
