@file:OptIn(InternalComposeUiApi::class, ExperimentalForeignApi::class)

package com.isycat.cardstudio.modules.entry

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.platform.DefaultArchitectureComponentsOwner
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.hasInvalidations
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.enableSavedStateHandles
import androidx.navigationevent.NavigationEventInput
import com.isycat.cardstudio.modules.ViewInput
import com.isycat.cardstudio.modules.ViewModifiers
import com.isycat.cardstudio.modules.ViewPicture
import com.isycat.cardstudio.modules.ViewPlace
import com.isycat.cardstudio.modules.ViewSize
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Picture
import org.jetbrains.skia.PictureRecorder
import org.jetbrains.skia.Rect
import kotlin.coroutines.ContinuationInterceptor
import kotlin.experimental.ExperimentalNativeApi
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

internal actual fun moduleView(parent: Long, place: ViewPlace, content: @Composable () -> Unit): ModuleView =
    throw UnsupportedOperationException("a view outside a page is drawn as a picture")

internal actual fun drawnView(scope: CoroutineScope, pointer: (String) -> Unit, content: @Composable () -> Unit): DrawnView =
    PictureView(checkNotNull(scope.coroutineContext[ContinuationInterceptor]), pointer, content)

/** The system's name of a pointer's shape. */
internal expect fun nameOf(icon: PointerIcon): String

/** What Compose's own windows give with a wheel's turn, for what reads the system's setting there. */
internal expect fun nativeWheel(wheel: ViewInput.Wheel): Any?

/** Compose drawn by the processor in the module's memory. All of it is on [thread], the interface's. */
private class PictureView(thread: ContinuationInterceptor, private val pointer: (String) -> Unit, content: @Composable () -> Unit) :
    DrawnView {
    private inner class Window : WindowInfo {
        override var isWindowFocused by mutableStateOf(false)
        override var containerSize by mutableStateOf(IntSize.Zero)
        override var containerDpSize by mutableStateOf(DpSize.Zero)
    }

    private val window = Window()
    private val owner = DefaultArchitectureComponentsOwner(enforceMainThread = false)

    /** Hears an Escape that nothing used, which closes the popup opened last. */
    private val back = object : NavigationEventInput() {
        fun pressed() = dispatchOnBackCompleted()
    }

    /** Has something for a frame to do. */
    private val wanted = Channel<Unit>(Channel.CONFLATED)
    private var wants = true

    /** Whether the picture is out of date. */
    private var stale = true

    private fun want() {
        wants = true
        wanted.trySend(Unit)
    }

    private fun invalidated() {
        stale = true
        want()
    }

    init {
        registerSkikoComposeImplementation()
    }

    private val recomposer = FrameRecomposer(thread, ::want)
    private val empty = PlatformContext.Empty()
    private val scene = CanvasLayersComposeScene(
        frameRecomposer = recomposer,
        platformContext = object : PlatformContext by empty {
            override val windowInfo get() = window
            override val architectureComponentsOwner get() = owner
            override fun setPointerIcon(pointerIcon: PointerIcon) = pointer(nameOf(pointerIcon))
        },
        invalidateLayout = ::invalidated,
        invalidateDraw = ::invalidated,
    )
    private val start = TimeSource.Monotonic.markNow()
    private var shape: ViewSize? = null
    private var bitmap = Bitmap()
    private var drawn: ViewPicture? = null
    private var number = 0L

    init {
        owner.navigationEventDispatcher.addInput(back)
        scene.setContent { content() }
        owner.enableSavedStateHandles()
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    private var asked: Job? = null

    override suspend fun picture(size: ViewSize, after: Long): ViewPicture = coroutineScope {
        // The program gave up the request before, which may not have ended here yet.
        asked?.cancelAndJoin()
        asked = coroutineContext.job
        resize(size)
        while (true) {
            if (!wants) {
                drawn?.takeIf { it.number != after }?.let { return@coroutineScope it }
                wanted.receive()
                continue
            }
            if (frame()) return@coroutineScope checkNotNull(drawn)
            // What waits for a frame is run at a screen's pace, though it draws nothing.
            delay(FRAME)
        }
        error("the loop ends with a picture")
    }

    private fun resize(size: ViewSize) {
        if (size == shape) return
        require(size.width > 0 && size.height > 0) { "a view of ${size.width} by ${size.height} pixels can't be drawn" }
        shape = size
        val density = Density(size.density, size.fontScale)
        val pixels = IntSize(size.width, size.height)
        scene.density = density
        scene.size = pixels
        window.containerSize = pixels
        window.containerDpSize = DpSize((size.width / size.density).dp, (size.height / size.density).dp)
        invalidated()
    }

    /** Runs a frame; whether it drew a new picture. */
    private suspend fun frame(): Boolean {
        wants = false
        val now = start.elapsedNow().inWholeNanoseconds
        recomposer.performFrame(now)
        if (!stale && !scene.hasInvalidations()) return false
        scene.measureAndLayout()
        // What layout wrote and a composition reads (a popup shows once its anchor is placed) shows in this frame too.
        recomposer.performFrame(now)
        scene.measureAndLayout()
        stale = false
        draw()
        if (scene.hasInvalidations()) invalidated()
        return true
    }

    private suspend fun draw() {
        val size = checkNotNull(shape)
        if (bitmap.width != size.width || bitmap.height != size.height) {
            drawn = null
            bitmap.close()
            bitmap = Bitmap()
            val info = ImageInfo(size.width, size.height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
            check(bitmap.allocPixels(info, info.minRowBytes)) { "no memory for ${size.width} by ${size.height} pixels" }
        }
        val recorder = PictureRecorder()
        scene.draw(recorder.beginRecording(Rect.makeWH(size.width.toFloat(), size.height.toFloat())).asComposeCanvas())
        val picture = recorder.finishRecordingAsPicture()
        try {
            paint(picture, size)
        } finally {
            picture.close()
            recorder.close()
        }
        val pixels = checkNotNull(bitmap.peekPixels()) { "the picture has no pixels" }
        drawn = ViewPicture(++number, pixels.addr.toLong(), size.width, size.height)
    }

    /** Paints [picture] in bands, on as many threads as the computer has to spare: a large window takes one of them too long. */
    private suspend fun paint(picture: Picture, size: ViewSize) = coroutineScope {
        val bands = Channel<Int>(BANDS)
        repeat(BANDS) { bands.trySend(it) }
        bands.close()
        repeat(THREADS) {
            launch(Dispatchers.Default) {
                val canvas = Canvas(bitmap)
                for (band in bands) {
                    val saved = canvas.save()
                    canvas.clipRect(Rect.makeLTRB(0f, edge(band, size), size.width.toFloat(), edge(band + 1, size)))
                    canvas.clear(0)
                    canvas.drawPicture(picture)
                    canvas.restoreToCount(saved)
                }
                canvas.close()
            }
        }
    }

    private fun edge(band: Int, size: ViewSize) = (size.height * band / BANDS).toFloat()

    override fun input(input: ViewInput) = when (input) {
        is ViewInput.Pointer -> turn(input)
        is ViewInput.Press -> press(input)
    }

    private fun turn(input: ViewInput.Pointer) {
        fun held(button: Int) = input.buttons and (1 shl button) != 0
        val held = input.modifiers
        scene.sendPointerEvent(
            eventType = ViewInput.Pointer.TYPES[input.type],
            position = Offset(input.x, input.y),
            scrollDelta = Offset(input.scrollX, input.scrollY),
            buttons = PointerButtons(held(0), held(1), held(2), isBackPressed = held(BACK), isForwardPressed = held(FORWARD)),
            keyboardModifiers = PointerKeyboardModifiers(
                isCtrlPressed = held and ViewModifiers.CONTROL != 0,
                isMetaPressed = held and ViewModifiers.META != 0,
                isAltPressed = held and ViewModifiers.ALT != 0,
                isShiftPressed = held and ViewModifiers.SHIFT != 0,
                isAltGraphPressed = held and ViewModifiers.ALT_GRAPH != 0,
            ),
            nativeEvent = input.wheel?.let(::nativeWheel),
            button = input.button.takeIf { it >= 0 }?.let(::PointerButton),
        )
    }

    private fun press(input: ViewInput.Press) {
        val held = input.modifiers
        // Alt Graph is how a character is typed, not a shortcut, though Windows holds Control and Alt with it.
        val types = held and ViewModifiers.ALT_GRAPH != 0
        val event = KeyEvent(
            key = Key(input.key),
            type = if (input.down) KeyEventType.KeyDown else KeyEventType.KeyUp,
            codePoint = input.character,
            isCtrlPressed = !types && held and ViewModifiers.CONTROL != 0,
            isMetaPressed = held and ViewModifiers.META != 0,
            isAltPressed = !types && held and ViewModifiers.ALT != 0,
            isShiftPressed = held and ViewModifiers.SHIFT != 0,
            // With none, Compose takes the modifiers held as it last saw a key.
            nativeEvent = Pressed,
        )
        if (!scene.sendKeyEvent(event) && input.down && input.key == Key.Escape.keyCode) back.pressed()
    }

    override fun focused(focused: Boolean) {
        window.isWindowFocused = focused
    }

    override fun close() {
        owner.navigationEventDispatcher.removeInput(back)
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        owner.viewModelStore.clear()
        scene.close()
        recomposer.close()
        // What still paints in it ends first.
        val painting = asked ?: return bitmap.close()
        painting.invokeOnCompletion { bitmap.close() }
        painting.cancel()
    }

    private object Pressed

    private companion object {
        val FRAME = 16.milliseconds
        const val BANDS = 24
        const val MOST_THREADS = 8
        const val BACK = 3
        const val FORWARD = 4

        @OptIn(ExperimentalNativeApi::class)
        val THREADS = Platform.getAvailableProcessors().coerceIn(1, MOST_THREADS)
    }
}
