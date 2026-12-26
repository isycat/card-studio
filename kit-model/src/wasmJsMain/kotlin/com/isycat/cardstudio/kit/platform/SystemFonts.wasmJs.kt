package com.isycat.cardstudio.kit.platform

import org.jetbrains.skia.Data
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Typeface

/** The font file text falls back on where the card's own fonts lack a letter: the browser gives a page no system fonts. */
var fallbackFont: ByteArray? = null

actual fun systemTypeface(vararg families: String): Typeface =
    fallbackFont?.let { runCatching { FontMgr.default.makeFromData(Data.makeFromBytes(it)) }.getOrNull() } ?: Typeface.makeEmpty()
