package com.isycat.cardstudio.ui

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import com.isycat.cardstudio.core.ImageSource
import com.isycat.cardstudio.core.LayerImage
import com.isycat.cardstudio.core.LayerTag
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeFalse
import java.awt.Color
import java.awt.Font
import java.awt.Frame
import java.awt.GradientPaint
import java.awt.GraphicsEnvironment
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities
import kotlin.test.Test

/**
 * Times the sheet preview on a full sheet of full-size, three-layer cards: frames while zooming in and out a wheel
 * notch at a time, as a user would, and steady frames at a few zooms once the screen copies are ready. Run with
 * `gradlew :app:zoomBenchmark`; the results go to build/benchmark.
 *
 * It runs twice: offscreen, drawn on the CPU (zoom.txt), which runs anywhere; and in a real window drawn the way the
 * app is, on the GPU (zoom-window.txt), which needs a screen and opens a window for the half minute it takes.
 */
class ZoomBenchmarkTest {
    private val out = File(System.getProperty("cardstudio.benchmarkDir") ?: "build/benchmark").apply { mkdirs() }

    @Test
    fun `zoom a full sheet`() {
        val scene = fullSheet()
        val compose =
            ImageComposeScene(WIDTH, HEIGHT, Density(DENSITY)) {
                CardStudioTheme { SheetScreen(scene.actions) }
            }
        var clock = 0L

        fun frame(): Double {
            Snapshot.sendApplyNotifications()
            val start = System.nanoTime()
            compose.render(clock).close()
            clock += FRAME_NANOS
            return (System.nanoTime() - start) / NANOS_PER_MS
        }

        val report = Report()
        runBlocking {
            measure(scene.view, report, frame = { frame() }) {
                val deadline = System.currentTimeMillis() + SETTLE_TIMEOUT_MS
                do {
                    frame()
                    delay(SETTLE_POLL_MS)
                } while (busy() && System.currentTimeMillis() < deadline)
                repeat(2) { frame() }
            }
        }
        compose.close()
        File(out, "zoom.txt").writeText("Offscreen, on the CPU, ${WIDTH}x$HEIGHT at ${DENSITY}x\n${report.text}")
    }

    @Test
    fun `zoom a full sheet in a window`() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Needs a screen")
        val scene = fullSheet()
        val done = CompletableFuture<String>()
        lateinit var window: ComposeWindow
        SwingUtilities.invokeAndWait {
            window = ComposeWindow()
            window.title = "cardSTUDIO zoom benchmark"
            // As big as the screen allows, as the app is usually used.
            window.bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
            window.extendedState = Frame.MAXIMIZED_BOTH
            window.setContent {
                CardStudioTheme { SheetScreen(scene.actions) }
                LaunchedEffect(Unit) {
                    val report = Report()
                    var last = withFrameNanos { it }

                    // The time from one frame to the next, each asked for after a change, is what a frame costs.
                    suspend fun frame(): Double {
                        val now = withFrameNanos { it }
                        return ((now - last) / NANOS_PER_MS).also { last = now }
                    }
                    runCatching {
                        measure(scene.view, report, frame = { frame() }) {
                            val deadline = System.currentTimeMillis() + SETTLE_TIMEOUT_MS
                            while (busy() && System.currentTimeMillis() < deadline) delay(SETTLE_POLL_MS)
                            repeat(2) { frame() }
                        }
                        val size = window.contentPane.size
                        val screenScale = window.graphicsConfiguration.defaultTransform.scaleX
                        "In a window, ${size.width}x${size.height} at ${screenScale}x, drawn with ${window.renderApi}\n${report.text}"
                    }.fold(done::complete, done::completeExceptionally)
                }
            }
            window.isVisible = true
        }
        try {
            File(out, "zoom-window.txt").writeText(done.get(WINDOW_TIMEOUT_MINUTES, TimeUnit.MINUTES))
        } finally {
            SwingUtilities.invokeAndWait { window.dispose() }
        }
    }

    /** One line per measure, with its frame times. */
    private class Report {
        private val builder = StringBuilder()
        val text: String get() = builder.toString()

        fun line(label: String, times: List<Double>) {
            val sorted = times.sorted()
            val text =
                "%-34s frames %3d  median %8.1f ms  p90 %8.1f ms  max %8.1f ms  total %9.0f ms".format(
                    label,
                    times.size,
                    sorted[sorted.size / 2],
                    sorted[(sorted.size * P90).toInt().coerceAtMost(sorted.lastIndex)],
                    sorted.last(),
                    times.sum(),
                )
            println(text)
            builder.appendLine(text)
        }
    }

    private companion object {
        const val WIDTH = 1920
        const val HEIGHT = 1080
        const val DENSITY = 1.25f
        const val CARDS = 9
        const val CARD_W = 2857
        const val CARD_H = 4000
        const val STEADY_FRAMES = 20
        const val ZOOM_NOTCHES = 24
        const val FRAME_NANOS = 16_000_000L
        const val NANOS_PER_MS = 1e6
        const val SETTLE_TIMEOUT_MS = 120_000L
        const val SETTLE_POLL_MS = 20L
        const val WINDOW_TIMEOUT_MINUTES = 5L
        const val P90 = 0.9
        const val PERCENT = 100

        /**
         * The measures: fitted, then zooming in a notch per frame about the middle of the view (the middle of the
         * page, so it stays on cards) without waiting for sharper copies, as scrolling does; then steady at a few
         * zooms once the copies are ready, and zooming back out. [frame] draws a frame and times it; [settle] waits
         * for the copies being made.
         */
        suspend fun measure(view: SheetView, report: Report, frame: suspend () -> Double, settle: suspend () -> Unit) {
            // Panning a pixel back and forth makes every frame draw the whole view again, as a drag does.
            suspend fun steady(): List<Double> = (0 until STEADY_FRAMES).map { i ->
                view.pan(Offset(if (i % 2 == 0) 1f else -1f, 0f))
                frame()
            }

            suspend fun zooming(factor: Float): List<Double> = (0 until ZOOM_NOTCHES).map {
                view.zoom(factor)
                frame()
            }

            settle()
            view.fit()
            settle()
            report.line("fitted, steady", steady())
            report.line("zooming in, a notch per frame", zooming(SheetView.WHEEL_STEP))
            listOf(0.25f, 0.5f, 1f, 2f).forEach { scale ->
                view.zoom(scale / view.scale)
                settle()
                report.line("at ${(scale * PERCENT).toInt()}%, steady", steady())
            }
            report.line("zooming out, a notch per frame", zooming(1 / SheetView.WHEEL_STEP))
        }

        fun busy() = Previews.busy || ProcessedPreviews.busy

        /** Nine full-size cards, each with its art, a White underbase and a Gloss layer over it. */
        fun fullSheet(): Scene {
            val scene = Scene()
            scene.state.addCards((0 until CARDS).map { card(it) })
            val white = scene.state.createTag("White") ?: LayerTag.WHITE
            val gloss = scene.state.createTag("Gloss")!!
            scene.state.cards.forEach { card ->
                scene.state.addLayer(card.id, underbase)
                scene.state.setTag(card.id, 1, white)
                scene.state.addLayer(card.id, varnish)
                scene.state.setTag(card.id, 2, gloss)
            }
            return scene
        }

        val underbase: LayerImage = flat("white.png", Color(255, 255, 255, 230))
        val varnish: LayerImage = flat("gloss.png", Color(200, 220, 255, 120))

        fun flat(name: String, colour: Color): LayerImage {
            val image = BufferedImage(CARD_W, CARD_H, BufferedImage.TYPE_INT_ARGB)
            image.createGraphics().apply {
                color = colour
                fillRoundRect(0, 0, CARD_W, CARD_H, CARD_W / 16, CARD_W / 16)
                dispose()
            }
            return LayerImage(ImageSource.FromFile(File(name)), image)
        }

        fun card(seed: Int): LayerImage {
            val image = BufferedImage(CARD_W, CARD_H, BufferedImage.TYPE_INT_ARGB)
            image.createGraphics().apply {
                setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                val hue = seed / CARDS.toFloat()
                paint =
                    GradientPaint(
                        0f,
                        0f,
                        Color.getHSBColor(hue, 0.5f, 0.95f),
                        CARD_W.toFloat(),
                        CARD_H.toFloat(),
                        Color.getHSBColor(hue, 0.7f, 0.5f),
                    )
                fillRoundRect(0, 0, CARD_W, CARD_H, CARD_W / 16, CARD_W / 16)
                color = Color.WHITE
                font = Font(Font.SANS_SERIF, Font.BOLD, CARD_H / 16)
                drawString("Card ${seed + 1}", CARD_W / 14, CARD_H / 10)
                dispose()
            }
            return LayerImage(ImageSource.FromFile(File("card$seed.png")), image)
        }
    }
}
