package com.isycat.cardstudio.kit.platform

import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.cardstudio.layered.LayeredFiles
import com.isycat.cardstudio.layered.PixelLayer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors

actual fun singleThread(name: String): CoroutineDispatcher =
    Executors.newSingleThreadExecutor { Thread(it, name).apply { isDaemon = true } }.asCoroutineDispatcher()

actual suspend fun writeLayered(file: LocalFile, width: Int, height: Int, parts: List<LayeredPart>) =
    LayeredFiles.write(file, width, height, parts.map { PixelLayer(it.name, it.width, it.height, it.rgba, it.left, it.top) })

actual fun openExported(file: LocalFile): Result<Unit> = LayeredFiles.openWithOs(file)
