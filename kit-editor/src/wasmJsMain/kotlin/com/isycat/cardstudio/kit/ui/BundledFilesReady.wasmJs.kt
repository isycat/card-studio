package com.isycat.cardstudio.kit.ui

import androidx.compose.runtime.Composable
import com.isycat.cardstudio.kit.platform.PageWork
import com.isycat.cardstudio.kit.platform.SiteFiles

@Composable
actual fun WhenBundledFilesReady(prefix: String, parse: suspend () -> Unit, content: @Composable () -> Unit) {
    WhenLoaded(
        "the card designs",
        prefix,
        prefix in parsed,
        {
            PageWork.during {
                SiteFiles.load(prefix)
                parse()
            }
            parsed += prefix
        },
        content,
    )
}

// The prefixes whose files have been fetched and parsed.
private val parsed = mutableSetOf<String>()
