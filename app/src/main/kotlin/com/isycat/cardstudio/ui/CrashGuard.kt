package com.isycat.cardstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import com.isycat.cardstudio.config.ConfigUtils
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.time.LocalDateTime

/**
 * Makes failures impossible to lose. Compose Desktop swallows exceptions thrown on the UI thread during
 * composition/render, freezing the window with no trace. [CrashGuard] intercepts them via the window exception
 * handler AND the JVM uncaught handler, appends the stacktrace to `~/.cardstudio/crash.log`, and surfaces it
 * on screen ([FatalErrorScreen]) instead of a silent freeze.
 */
object CrashGuard {
    /** The last fatal throwable, or null; observed by [CrashBoundary] to replace the UI with the stacktrace. */
    val error = mutableStateOf<Throwable?>(null)

    fun install() {
        Thread.setDefaultUncaughtExceptionHandler { _, e -> report("uncaught", e) }
    }

    fun report(where: String, e: Throwable) {
        runCatching {
            ConfigUtils.getConfigFile("crash.log").appendText(
                "\n=== ${LocalDateTime.now()} [$where] ${Thread.currentThread().name} ===\n" + e.stackTraceToString() + "\n",
            )
        }
        // Also to stderr; never let the reporting itself throw.
        runCatching { System.err.println("[CRASH/$where] ${e.stackTraceToString()}") }
        // `error` is Compose state and report() is called from any thread: writing Compose state off the UI thread can
        // corrupt the global snapshot, so marshal the write to the EDT.
        runCatching { java.awt.EventQueue.invokeLater { error.value = e } }
    }
}

/** Provides the Compose window exception handler so a throw during render is reported (not swallowed).
 *  Wrap the whole `application {}` content in this. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ProvideCrashHandler(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalWindowExceptionHandlerFactory provides WindowExceptionHandlerFactory {
            WindowExceptionHandler { e -> CrashGuard.report("compose", e) }
        },
    ) { content() }
}

/** Renders [content], or the crash screen if a fatal error has been reported. Wrap the window's content. */
@Composable
fun CrashBoundary(content: @Composable () -> Unit) {
    val e = CrashGuard.error.value
    if (e != null) FatalErrorScreen(e) { CrashGuard.error.value = null } else content()
}

@Composable
private fun FatalErrorScreen(e: Throwable, onDismiss: () -> Unit) {
    val trace = remember(e) { e.stackTraceToString() }
    Box(Modifier.fillMaxSize().background(Color(0xFF170D10)).padding(20.dp)) {
        Column(Modifier.fillMaxSize()) {
            Text(
                "⚠  Something crashed",
                color = Color(0xFFFF5C7A),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                e.toString(),
                color = Color(0xFFFFB3C1),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            SelectionContainer(
                Modifier.weight(1f).fillMaxWidth()
                    .background(Color(0xFF0E0A0C), RoundedCornerShape(8.dp)).padding(12.dp),
            ) {
                Text(
                    trace,
                    color = Color(0xFFD0D0D0),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(trace), null) }) {
                    Text("Copy")
                }
                Button(onClick = onDismiss) { Text("Dismiss") }
                Text(
                    "logged to ~/.cardstudio/crash.log",
                    color = Color(0xFF8A8A8A),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
        }
    }
}
