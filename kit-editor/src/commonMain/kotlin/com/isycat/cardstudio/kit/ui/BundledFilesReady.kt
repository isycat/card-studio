package com.isycat.cardstudio.kit.ui

import androidx.compose.runtime.Composable

/**
 * Shows [content] once the files a plugin carries under [prefix] (`riftbound/`), its basics among them (the kit's
 * Basics), are there to read. On the desktop that's at once, but the first time, when the basics are downloaded; in the
 * browser once they've been fetched from the web app's site (as its `res/index.txt` lists them). Until then it shows
 * that they're loading, or why that failed ([WhenLoaded]: it tries again until it gets them).
 */
@Composable
fun WhenBundledFilesReady(prefix: String, content: @Composable () -> Unit) = WhenBundledFilesReady(prefix, {}, content)

/**
 * [WhenBundledFilesReady], and in the browser once [parse] has parsed what [content]'s first frame reads of them, too:
 * it would otherwise be done in that frame, on top of laying [content] out. On the desktop [parse] isn't called, and each
 * is parsed when it's first read.
 */
@Composable
expect fun WhenBundledFilesReady(prefix: String, parse: suspend () -> Unit, content: @Composable () -> Unit)
