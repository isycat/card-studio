package com.isycat.cardstudio.kit.io

actual fun environmentVariable(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }
