package com.isycat.cardstudio.kit.platform

import kotlinx.coroutines.withContext
import toolkit.shell.Web

actual val filesStay: Boolean get() = true

actual suspend fun fetchBytes(url: String): ByteArray = withContext(ioDispatcher) { Web.get(url) }
    ?: throw IllegalArgumentException("The web address didn't answer with a file")
