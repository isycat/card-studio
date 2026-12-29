package com.isycat.cardstudio.kit.testing

import com.isycat.compose.ditto.CaretOffer

/** [text] once this offer is taken, as a shared text field puts it in: one space where it ends in one and one follows already. */
fun CaretOffer.putInto(text: String): String {
    val after = text.substring(replaces.last + 1)
    return text.substring(0, replaces.first) + this.text + if (this.text.endsWith(' ')) after.removePrefix(" ") else after
}
