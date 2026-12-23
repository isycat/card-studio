package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.graphics.ImageBitmap
import com.isycat.cardstudio.kit.text.IconMarkup

/** Markup and icons for testing the fields: every one-letter token and `[tap]` is a square icon; others are text. */
internal object TestIcons {
    val markup = IconMarkup(":-_ .+/")
    private val square = FieldIcon(ImageBitmap(32, 32), tinted = false)
    val icons = TokenIcons { token -> square.takeIf { token.name.length == 1 || token.name == "tap" } }
}
