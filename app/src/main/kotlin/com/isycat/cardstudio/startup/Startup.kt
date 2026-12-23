package com.isycat.cardstudio.startup

import java.awt.SplashScreen
import java.io.File
import java.time.Duration
import java.time.Instant

/**
 * cardSTUDIO starting up. Each [step] is shown on the splash screen while there is one (the exe has the JVM show it
 * the moment it starts, see [SplashImage], and it closes by itself when the window opens), and noted, with how long
 * after the process started it began, in [log], written by [finish], so a slow start can be traced to its step.
 */
class Startup(private val log: () -> File) {
    private val began: Instant = ProcessHandle.current().info().startInstant().orElseGet(Instant::now)
    private val lines = mutableListOf<String>()
    private val splash: SplashScreen? = runCatching { SplashScreen.getSplashScreen() }.getOrNull()

    init {
        record(if (splash != null) "Started, splash showing" else "Started, without a splash")
    }

    /** Now doing [text], [progress] of the way (0 to 1) when that's known. */
    fun step(text: String, progress: Float? = null) {
        record(text)
        val screen = splash ?: return
        runCatching {
            if (!screen.isVisible) return
            val g = screen.createGraphics()
            try {
                SplashArt.paintStatus(g, text, progress)
            } finally {
                g.dispose()
            }
            screen.update()
        }
    }

    /** Notes [text] in the log, not on the splash. */
    fun record(text: String) {
        val ms = Duration.between(began, Instant.now()).toMillis()
        synchronized(lines) { lines += "%7d ms  %s".format(ms, text) }
    }

    /** Notes [text] as the last step and writes the log, replacing the last start's. */
    fun finish(text: String) {
        record(text)
        val all = synchronized(lines) { lines.joinToString("\n", postfix = "\n") }
        runCatching { log().writeText(all) }
    }

    companion object {
        /** What the splash says before the app's code has run. */
        const val FIRST_STEP = "Starting…"
    }
}
