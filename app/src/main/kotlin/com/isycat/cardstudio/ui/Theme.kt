package com.isycat.cardstudio.ui

import androidx.compose.runtime.Composable
import com.isycat.cardstudio.shell.ShellTheme

/**
 * The theme (the shell's [ShellTheme]: colours, shapes and the bundled Roboto) plus the crash boundary inside it: if a
 * render throws, the stacktrace shows here instead of a freeze. Layer-type pill colours live in [LayerPill].
 */
@Composable
fun CardStudioTheme(content: @Composable () -> Unit) {
    ShellTheme { CrashBoundary(content) }
}
