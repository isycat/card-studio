package com.isycat.cardstudio.kit.platform

// Compose's Linux clipboard has text and files alone, so a picture is pasted by copying its file.
internal actual fun clipboardPicture(): ByteArray? = null
