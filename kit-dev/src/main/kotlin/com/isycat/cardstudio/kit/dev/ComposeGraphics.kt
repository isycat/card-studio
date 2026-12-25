package com.isycat.cardstudio.kit.dev

import androidx.compose.ui.ImageComposeScene

/**
 * For a test that makes pictures or paths with no window or scene: Compose has none before its first scene is made, which
 * in the app is the window.
 */
fun useComposeGraphics() = ImageComposeScene(1, 1).close()
