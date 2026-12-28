package com.isycat.cardstudio.modules.entry

import androidx.compose.runtime.Composable
import com.isycat.cardstudio.modules.ViewPlace
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** The program's own main thread: macOS has windows on no other. */
internal actual fun interfaceThread(): CoroutineDispatcher = Dispatchers.Main

internal actual fun moduleView(parent: Long, place: ViewPlace, content: @Composable () -> Unit): ModuleView =
    throw UnsupportedOperationException("Compose's macOS window can't be put inside another one yet")
