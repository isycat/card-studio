package com.isycat.cardstudio.ui

import com.isycat.cardstudio.core.CardSize
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.PageFrame
import java.io.File
import java.util.Locale

fun Double.mm(): String = String.format(Locale.ROOT, "%.1f", this)

fun CardSize.describe(): String = "$widthPx × $heightPx px  ·  ${widthMm.mm()} × ${heightMm.mm()} mm"

fun PageFrame.describe(): String = "$widthPx × $heightPx px  ·  ${widthMm.mm()} × ${heightMm.mm()} mm"

fun Int.plural(word: String): String = "$this $word${if (this == 1) "" else "s"}"

/** Where an image came from, in full: its file's path or web address, or that it was pasted and is saved with the project. */
val LayerImage.sourceText: String
    get() = when (val source = source) {
        is ImageSource.FromFile -> source.file.absolutePath
        is ImageSource.FromWeb -> source.url
        is ImageSource.Pasted -> "${source.label}, saved beside the project when it's saved"
    }

/** The image's file, when it has one. */
val LayerImage.file: File? get() = (source as? ImageSource.FromFile)?.file

/** The web address the image was downloaded from, when it was. */
val LayerImage.url: String? get() = (source as? ImageSource.FromWeb)?.url
