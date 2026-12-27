package com.isycat.cardstudio.kit.io

import toolkit.files.FilePath

actual val settingsFolder: FilePath? get() = null

actual fun environmentVariable(name: String): String? = null

actual fun fileInside(folder: FilePath, path: String): ByteArray? = null

actual fun writeFile(file: FilePath, bytes: ByteArray) = Unit
