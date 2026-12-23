package com.isycat.cardstudio.kit.io

actual fun localFile(path: String): LocalFile? = null

actual fun localFile(dir: LocalFile, path: String): LocalFile? = null

actual fun wholePath(file: LocalFile): String = file.fileName

actual fun canonicalPath(file: LocalFile): String? = null

actual fun isAbsolutePath(path: String): Boolean = path.startsWith("/")
