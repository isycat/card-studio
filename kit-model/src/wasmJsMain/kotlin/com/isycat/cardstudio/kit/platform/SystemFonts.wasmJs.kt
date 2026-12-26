package com.isycat.cardstudio.kit.platform

import com.isycat.cardstudio.kit.io.BundledFiles
import org.jetbrains.skia.Data
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Typeface

actual fun systemTypeface(vararg families: String): Typeface =
    BundledFiles.read(BundledFiles.FALLBACK_FONT)?.let { runCatching { FontMgr.default.makeFromData(Data.makeFromBytes(it)) }.getOrNull() }
        ?: Typeface.makeEmpty()
