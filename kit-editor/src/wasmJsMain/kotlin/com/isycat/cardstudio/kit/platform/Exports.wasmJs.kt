package com.isycat.cardstudio.kit.platform

import com.isycat.cardstudio.kit.io.BundledFiles
import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.cardstudio.kit.io.name
import com.isycat.cardstudio.kit.io.writeBytes
import com.isycat.cardstudio.layered.LayeredDocuments
import com.isycat.cardstudio.layered.PixelLayer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

actual fun singleThread(name: String): CoroutineDispatcher = Dispatchers.Default

actual suspend fun writeLayered(file: LocalFile, width: Int, height: Int, parts: List<LayeredPart>) {
    val layers = parts.map { PixelLayer(it.name, it.width, it.height, it.rgba, it.left, it.top) }
    val bytes = when (file.name.substringAfterLast('.', "").lowercase()) {
        "psd" -> LayeredDocuments.psd(width, height, layers)
        "afphoto" -> LayeredDocuments.afphoto(affinityTemplate(), file.name, width, height, layers)
        else -> throw IllegalArgumentException("${file.name}: layered files are .psd or .afphoto")
    }
    file.writeBytes(bytes)
}

actual fun openExported(file: LocalFile): Result<Unit> = Result.success(Unit)

/** The Affinity template the web app's site serves (its document stored uncompressed), fetched the first time. */
private suspend fun affinityTemplate(): ByteArray =
    BundledFiles.read(AFFINITY_TEMPLATE) ?: fetchBytes("res/$AFFINITY_TEMPLATE").also { BundledFiles.keep(AFFINITY_TEMPLATE, it) }

private const val AFFINITY_TEMPLATE = "layered/template.afphoto"
