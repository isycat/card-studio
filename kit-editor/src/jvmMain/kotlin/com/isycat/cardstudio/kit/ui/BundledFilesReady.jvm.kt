package com.isycat.cardstudio.kit.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.isycat.cardstudio.kit.io.BasicsStore
import com.isycat.cardstudio.kit.io.BundledFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
actual fun WhenBundledFilesReady(prefix: String, parse: suspend () -> Unit, content: @Composable () -> Unit) {
    val basics = remember(prefix) { BundledFiles.basics(prefix) }
    val here = remember(prefix) { basics == null || BasicsStore.shared.filesHere(basics) != null }
    WhenLoaded("the card designs", prefix, here, {
        withContext(Dispatchers.IO) { basics?.let(BasicsStore.shared::files) }
    }, content)
}
