package com.isycat.cardstudio.kit.text

import org.jetbrains.skia.Font
import org.jetbrains.skia.Rect

/**
 * The box [text]'s ink covers when it is set in this font from 0 on the baseline, glyph by glyph with no kerning; empty
 * when nothing shows. Skia's own Font.measureText gives a wrong box outside the JVM, where it reads a string's length
 * in the wrong unit.
 */
fun Font.inkOf(text: String): Rect {
    val glyphs = getStringGlyphs(text)
    val widths = getWidths(glyphs)
    var ink: Rect? = null
    var x = 0f
    getBounds(glyphs).forEachIndexed { i, glyph ->
        if (glyph.width > 0f && glyph.height > 0f) {
            val here = Rect(glyph.left + x, glyph.top, glyph.right + x, glyph.bottom)
            ink =
                ink?.let {
                    Rect(minOf(it.left, here.left), minOf(it.top, here.top), maxOf(it.right, here.right), maxOf(it.bottom, here.bottom))
                }
                    ?: here
        }
        x += widths[i]
    }
    return ink ?: Rect.makeWH(0f, 0f)
}
