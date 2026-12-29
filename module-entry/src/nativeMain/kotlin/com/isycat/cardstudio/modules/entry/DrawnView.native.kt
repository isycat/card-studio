@file:OptIn(InternalComposeUiApi::class)

package com.isycat.cardstudio.modules.entry

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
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
import com.isycat.cardstudio.cards.LocalPictureStage
import com.isycat.cardstudio.modules.ViewInput
import com.isycat.cardstudio.modules.ViewModifiers
import com.isycat.cardstudio.modules.ViewPicture
import com.isycat.cardstudio.modules.ViewPlace
import com.isycat.cardstudio.modules.ViewSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.jetbrains.skia.Picture
import org.jetbrains.skia.PictureRecorder
import org.jetbrains.skia.RTreeFactory
import org.jetbrains.skia.Rect
import kotlin.concurrent.Volatile
import kotlin.coroutines.ContinuationInterceptor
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

/**
 * Compose drawn by the processor in the module's memory. All of it but the painting is on [thread], the interface's.
 *
 * The program is given what changed: the tiles painted otherwise than before, and where the pictures on the [stage] are,
 * which nothing is painted for. It has those at once, also while tiles are painted.
 */
private class PictureView(
    private val thread: ContinuationInterceptor,
    private val pointer: (String) -> Unit,
    content: @Composable () -> Unit,
) : DrawnView {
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

    private val changes = ViewChanges()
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
    private val stage = Stage(::placed)
    private val painted = Tiles()

    /** Counts what the program has not seen yet. */
    private var number = 0L

    /** The painting under way, which goes on when the program gives up its request. */
    private var painting: Job? = null

    /** The newest frame's drawing, where the one before it is still painted. */
    @Volatile
    private var next: Picture? = null

    /** Where the pointer was last, in the view. */
    private var pointerAt: Offset? = null

    init {
        owner.navigationEventDispatcher.addInput(back)
        scene.setContent { CompositionLocalProvider(LocalPictureStage provides stage, content) }
        owner.enableSavedStateHandles()
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    private var asked: Job? = null

    private fun placed() {
        number++
        wanted.trySend(Unit)
    }

    override suspend fun picture(size: ViewSize, after: Long): ViewPicture = coroutineScope {
        // The program gave up the request before, which may not have ended here yet.
        asked?.cancelAndJoin()
        asked = coroutineContext.job
        // It has read what it was given.
        stage.release()
        painted.release()
        resize(size)
        while (true) {
            // The first picture of a size has all of it.
            if (number > after && painted.are(size)) return@coroutineScope painted.since(after, number, stage.placed)
            // Also while tiles are painted: a zoom moves the card's pictures at once, and what it writes in a panel comes after.
            if (wants) {
                if (frame() && (next == null || number > after)) continue
                // What waits for a frame is run at a screen's pace, though it draws nothing, or nothing that is painted yet.
                delay(FRAME)
            } else {
                wanted.receive()
            }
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

    /** Runs a frame; whether it has something painted. */
    private fun frame(): Boolean {
        wants = false
        val now = start.elapsedNow().inWholeNanoseconds
        recomposer.performFrame(now)
        if (!stale && !scene.hasInvalidations()) return false
        scene.measureAndLayout()
        // What layout wrote and a composition reads (a popup shows once its anchor is placed) shows in this frame too.
        recomposer.performFrame(now)
        scene.measureAndLayout()
        stale = false
        draw(checkNotNull(shape))
        if (scene.hasInvalidations()) invalidated()
        return true
    }

    private fun draw(size: ViewSize) {
        val recorder = PictureRecorder()
        // Each tile runs only the drawing that touches it.
        val places = RTreeFactory()
        val canvas = recorder.beginRecording(Rect.makeWH(size.width.toFloat(), size.height.toFloat()), places)
        val areas = changes.draw(canvas, size, scene::draw)
        val picture = recorder.finishRecordingAsPicture()
        recorder.close()
        places.close()
        painted.changed(size, areas)
        next?.close()
        next = picture
        if (painting == null) paintNext()
    }

    private fun paintNext() {
        val picture = next ?: return
        val size = checkNotNull(shape)
        next = null
        // It starts at once: the tiles take what changed before a newer drawing adds to it.
        val job = CoroutineScope(thread).launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                painted.paintAll(picture, size, pointerAt, { next != null }) {
                    wanted.trySend(Unit)
                    ++number
                }
            } finally {
                picture.close()
                painting = null
                wanted.trySend(Unit)
            }
            paintNext()
        }
        // It has ended already where no tile changed.
        if (job.isActive) painting = job
    }

    override fun input(input: ViewInput) = when (input) {
        is ViewInput.Pointer -> turn(input)
        is ViewInput.Press -> press(input)
    }

    private fun turn(input: ViewInput.Pointer) {
        fun held(button: Int) = input.buttons and (1 shl button) != 0
        val held = input.modifiers
        pointerAt = Offset(input.x, input.y)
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
        asked?.cancel()
        next?.close()
        next = null
        // What still paints ends first.
        val painting = painting ?: return freed()
        painting.invokeOnCompletion { freed() }
        painting.cancel()
    }

    private fun freed() {
        painted.close()
        stage.close()
    }

    private object Pressed

    private companion object {
        val FRAME = 4.milliseconds
        const val BACK = 3
        const val FORWARD = 4
    }
}
