package com.isycat.cardstudio.layered

import java.awt.Desktop
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Layered picture files on disk: a Photoshop document (.psd) or an Affinity Photo document (.afphoto) with one pixel
 * layer per [PixelLayer], named as given ([LayeredDocuments] makes them), and a way to open the file afterwards in
 * whatever app the system opens it with.
 *
 * Layers are listed bottom first. Writing is slow for big pictures (seconds), so call it off the UI thread.
 */
object LayeredFiles {
    /** The kinds of file [write] makes, by extension. */
    val EXTENSIONS = LayeredDocuments.EXTENSIONS

    /** Writes [layers] (bottom first) on a [width] x [height] canvas to [file], as its extension says. */
    fun write(file: File, width: Int, height: Int, layers: List<PixelLayer>) {
        when (file.extension.lowercase()) {
            "psd" -> writePsd(file, width, height, layers)
            "afphoto" -> writeAfphoto(file, width, height, layers)
            else -> throw IllegalArgumentException("${file.name}: layered files are .psd or .afphoto")
        }
    }

    /** A Photoshop document (RGB, 8 bits) with a pixel layer for each of [layers], bottom first. */
    fun writePsd(file: File, width: Int, height: Int, layers: List<PixelLayer>) {
        val bytes = LayeredDocuments.psd(width, height, layers)
        writeAtomically(file) { out -> out.write(bytes) }
    }

    /** An Affinity Photo 2 document (RGBA, 8 bits, sRGB) with a pixel layer for each of [layers], bottom first. */
    fun writeAfphoto(file: File, width: Int, height: Int, layers: List<PixelLayer>) {
        require(width > 0 && height > 0) { "The canvas needs at least one pixel" }
        val template = checkNotNull(LayeredFiles::class.java.getResourceAsStream(TEMPLATE)) { "The Affinity template is missing" }
            .use { it.readBytes() }
        val bytes = LayeredDocuments.afphoto(template, file.name, width, height, layers, file.absoluteFile.parent.orEmpty())
        writeAtomically(file) { out -> out.write(bytes) }
    }

    /**
     * Opens [file] with the app the system opens its kind of file with (Affinity Photo, Photoshop, an image viewer).
     * When there's none, shows it in the system's file browser instead. Fails only when neither works.
     */
    fun openWithOs(file: File): Result<Unit> = runCatching { Desktop.getDesktop().open(file) }
        .recoverCatching { reveal(file) }

    /** Shows [file] selected in the system's file browser, or its folder where that can't select a file. */
    fun reveal(file: File) {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        when {
            os.startsWith("windows") -> ProcessBuilder("explorer.exe", "/select,${file.absolutePath}").start()
            os.startsWith("mac") -> ProcessBuilder("open", "-R", file.absolutePath).start()
            else -> Desktop.getDesktop().open(file.absoluteFile.parentFile)
        }
    }

    /** Writes [file] in one go: a failure part way through leaves the old file, not half of the new one. */
    private fun writeAtomically(file: File, write: (java.io.OutputStream) -> Unit) {
        val target = file.absoluteFile
        val temp = File(target.parentFile, ".${target.name}.tmp")
        try {
            temp.outputStream().buffered().use(write)
            try {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            temp.delete()
        }
    }

    private const val TEMPLATE = "/com/isycat/cardstudio/layered/afphoto/template.afphoto"
}
