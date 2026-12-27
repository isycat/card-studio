package com.isycat.cardstudio.kit.platform

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

actual fun singleThread(name: String): CoroutineDispatcher = Dispatchers.Default
