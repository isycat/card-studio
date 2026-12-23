package com.isycat.cardstudio.kit.platform

/**
 * Whether the app has one thread, which also draws the UI, as in the browser: work done there is split up, so the page
 * keeps drawing. On the desktop it goes to other threads whole.
 */
expect val oneThread: Boolean

/** Lets the page draw and take input before going on, where the app has [oneThread]; nothing elsewhere. */
expect suspend fun pause()
