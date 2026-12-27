package com.isycat.cardstudio.kit.platform

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.newSingleThreadContext

actual val ioDispatcher: CoroutineDispatcher get() = Dispatchers.IO

// Kept for as long as the program runs: one for each game's cards.
@OptIn(ExperimentalCoroutinesApi::class, DelicateCoroutinesApi::class)
actual fun singleThread(name: String): CoroutineDispatcher = newSingleThreadContext(name)
