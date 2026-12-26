package com.isycat.cardstudio.kit.platform

import org.jetbrains.skia.Typeface

/**
 * The font for text whose families have no bundled font: the first of [families] the system has, or its nearest match. In
 * the browser, which has no system fonts to read, the font the page keeps for it.
 */
expect fun systemTypeface(vararg families: String): Typeface
