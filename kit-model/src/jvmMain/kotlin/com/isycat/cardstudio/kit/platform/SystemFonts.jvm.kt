package com.isycat.cardstudio.kit.platform

import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Typeface

actual fun systemTypeface(vararg families: String): Typeface =
    families.firstNotNullOfOrNull { FontMgr.default.matchFamilyStyle(it, FontStyle.NORMAL) }
        ?: FontMgr.default.legacyMakeTypeface("", FontStyle.NORMAL)
        ?: Typeface.makeEmpty()
