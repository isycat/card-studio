package com.isycat.cardstudio.modules.loader

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.isycat.compose.ditto.Text
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** Compose's macOS window can't be put inside another one yet, so the document says so. */
@Composable
internal actual fun LoadedView(document: LoadedDocument, modifier: Modifier) =
    Box(modifier, Alignment.Center) { Text("${document.title} can't be shown on macOS yet.") }

internal actual val interfaceThread: CoroutineDispatcher get() = Dispatchers.Main
