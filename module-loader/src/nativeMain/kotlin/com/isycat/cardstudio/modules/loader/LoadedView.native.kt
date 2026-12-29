@file:OptIn(ExperimentalForeignApi::class, InternalComposeUiApi::class, ExperimentalComposeUiApi::class)

package com.isycat.cardstudio.modules.loader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isAltGraphPressed
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isForwardPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.cards.PictureTile
import com.isycat.cardstudio.cards.PlacedPicture
import com.isycat.cardstudio.modules.ViewInput
import com.isycat.cardstudio.modules.ViewModifiers
import com.isycat.cardstudio.modules.ViewPicture
import com.isycat.cardstudio.modules.ViewSize
import com.isycat.cardstudio.modules.ViewTile
import com.isycat.editormodule.extension.LocalDocumentShown
import com.isycat.editormodule.frame.DocumentAction
import com.isycat.editormodule.frame.DocumentService
import com.isycat.editormodule.frame.DocumentState
import com.isycat.editormodule.frame.EditorBounds
import com.isycat.editormodule.frame.EmbeddedDocument
import com.isycat.editormodule.frame.EmbeddedKey
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toCPointer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Pixmap
import toolkit.appshell.keys.KeyChord
import toolkit.files.FilePath
import toolkit.ui.LocalInterfaceSize
import toolkit.ui.LocalTextFocus

/**
 * The document as the module draws it, pictures the program draws pixel for pixel in its own window, so that whatever the
 * window does with a tab's content (hides it, moves it, draws over it) it does with this one too.
 */
@Composable
internal actual fun LoadedView(document: LoadedDocument, modifier: Modifier) {
    val drawn = remember(document) { drawnOf(document) }
    var pixels by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    // The module has the person's interface size of its own.
    val size = ViewSize(pixels.width, pixels.height, density.density / LocalInterfaceSize.current, density.fontScale)
    if (LocalDocumentShown.current) {
        DisposableEffect(drawn) {
            document.ask { shown(it, true) }
            onDispose { document.ask { shown(it, false) } }
        }
        LaunchedEffect(drawn, size) { if (size.width > 0 && size.height > 0) drawn.follow(size) }
    }
    val keyboard = remember(document) { FocusRequester() }
    LaunchedEffect(document, document.keyboardAsked) { if (document.keyboardAsked > 0) keyboard.requestFocus() }
    Types(document)
    Box(
        modifier
            .onSizeChanged { pixels = it }
            .clipToBounds()
            .drawBehind { drawn.drawOn(this) }
            .pointerHoverIcon(iconOf(document.pointer))
            .pointerInput(document) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press) keyboard.requestFocus()
                        val input = event.input() ?: continue
                        document.ask { input(it, listOf(input)) }
                        event.changes.forEach { it.consume() }
                    }
                }
            }
            .onKeyEvent { event ->
                event.input()?.let { input -> document.ask { input(it, listOf(input)) } }
                // What the module leaves comes back by document.keys.
                true
            }
            .focusRequester(keyboard)
            .onFocusChanged { state -> document.ask { focused(it, state.isFocused) } }
            .focusTarget(),
    ) {
        KeysLeft(document)
    }
}

/** A field typed in inside the module has the window's text keys as one of the program's own has. */
@Composable
private fun Types(document: LoadedDocument) {
    val text = LocalTextFocus.current ?: return
    if (document.typing && LocalDocumentShown.current) {
        DisposableEffect(text, document) {
            text.entered(document)
            onDispose { text.left(document) }
        }
    }
}

/** The pictures of [document]'s view, kept while its tab is behind another. */
internal class Drawn(private val document: LoadedDocument) {
    /** The view's own drawing, by the corner of each part, and the parts of the pictures placed under it, by their ids. */
    private val tiles = HashMap<IntOffset, Image>()
    private val parts = HashMap<Long, PictureTile>()
    private var placed = emptyList<PlacedPicture>()
    private val content = ViewContent()

    /** The size of [tiles] together. */
    private var size = IntSize.Zero

    /** The number of the picture shown; what draws it reads it, to be drawn again with the next. */
    private var number by mutableStateOf(0L)
    private var closed = false

    /** The bytes taken over from the module so far. */
    var copied = 0L
        private set

    init {
        document.whenClosed {
            closed = true
            clear()
            parts.values.forEach { it.image.close() }
            parts.clear()
            placed = emptyList()
            number = 0
        }
    }

    private fun clear() {
        tiles.values.forEach { it.close() }
        tiles.clear()
    }

    fun drawOn(scope: DrawScope) {
        if (number == 0L) return
        content.drawOn(scope) { bounds ->
            placed.forEach { it.drawOn(this, bounds) }
            drawIntoCanvas { canvas ->
                for ((at, image) in tiles) {
                    val corner = Offset(at.x.toFloat(), at.y.toFloat())
                    if (bounds.overlaps(Rect(corner, Size(image.width.toFloat(), image.height.toFloat())))) {
                        canvas.nativeCanvas.drawImage(image, corner.x, corner.y)
                    }
                }
            }
        }
    }

    private fun show(picture: ViewPicture) {
        val now = IntSize(picture.width, picture.height)
        if (now != size) {
            clear()
            content.changed(Rect(0f, 0f, maxOf(now.width, size.width).toFloat(), maxOf(now.height, size.height).toFloat()))
        }
        size = now
        for (tile in picture.tiles) {
            val at = IntOffset(tile.x, tile.y)
            tiles.remove(at)?.close()
            if (tile.address != 0L) tiles[at] = tile.copied()
            content.changed(Rect(tile.x.toFloat(), tile.y.toFloat(), (tile.x + tile.width).toFloat(), (tile.y + tile.height).toFloat()))
        }
        val before = placed
        placed = picture.placed.map { its ->
            val shown = its.ids.zip(its.tiles) { id, tile -> parts.getOrPut(id) { PictureTile(tile.copied(), tile.x, tile.y) } }
            PlacedPicture(shown, its.left, its.top, its.scale, its.hole)
        }
        changesBetween(before, placed).forEach(content::changed)
        val ids = picture.placed.flatMapTo(HashSet()) { it.ids }
        for (id in parts.keys.filter { it !in ids }) parts.remove(id)?.image?.close()
        number = picture.number
    }

    /** Shows each picture of the view at [size], until it is cancelled. */
    suspend fun follow(size: ViewSize) {
        try {
            while (true) {
                val picture = document.answer { picture(it, size, number) }
                // The module's memory is the picture's only while the document is open.
                if (closed) return
                show(picture)
                withFrameNanos { }
            }
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (@Suppress("TooGenericExceptionCaught") problem: Exception) {
            document.failed(problem)
        }
    }

    private fun ViewTile.copied(): Image {
        val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
        val pixels = checkNotNull(address.toCPointer<ByteVar>()) { "the module gave no pixels" }
        val map = Pixmap.make(info, pixels.rawValue, rowBytes)
        copied += width * height * info.bytesPerPixel
        return Image.makeFromPixmap(map).also { map.close() }
    }
}

private fun drawnOf(document: LoadedDocument): Drawn = document.view as Drawn? ?: Drawn(document).also { document.view = it }

/** The keys the module left, given to the window as the host has those of an editor in another runtime (EmbeddedDocument). */
@Composable
private fun KeysLeft(document: LoadedDocument) {
    var keys by remember(document) { mutableStateOf<EmbeddedDocument?>(null) }
    LaunchedEffect(document) {
        val file = document.file ?: FilePath.of(document.title)
        val opened = EmbeddedDocument.open(LeftKeys(document), file, null, document.context.scope, document::failed)
        try {
            keys = opened
            awaitCancellation()
        } finally {
            opened.close()
        }
    }
    keys?.Content(Modifier.size(0.dp))
}

/** Only its keys are asked for: LoadedDocument has the document's state and saving. */
private class LeftKeys(private val document: LoadedDocument) : DocumentService {
    override suspend fun open(file: String, directory: String?): Long = 0

    override suspend fun place(handle: Long, bounds: EditorBounds?) = Unit

    override suspend fun state(handle: Long, awaitChange: Boolean): DocumentState =
        if (awaitChange) awaitCancellation() else DocumentState("", false, -1, emptyList(), emptyList(), "", "")

    override suspend fun act(handle: Long, action: DocumentAction, depth: Int): String? = null

    override suspend fun nextKey(handle: Long): EmbeddedKey? {
        // The window sees the double taps itself, as every key goes through it on its way to the module.
        for (key in document.keys) if (!key.doubleTap) return key.embedded()
        return null
    }

    private fun KeyChord.embedded() = EmbeddedKey(key, control, shift, alt, macControl)

    override suspend fun close(handle: Long) = Unit
}

private fun PointerEvent.input(): ViewInput? {
    val type = ViewInput.Pointer.TYPES.indexOf(type).takeIf { it >= 0 } ?: return null
    val change = changes.firstOrNull() ?: return null
    val held = listOf(
        buttons.isPrimaryPressed,
        buttons.isSecondaryPressed,
        buttons.isTertiaryPressed,
        buttons.isBackPressed,
        buttons.isForwardPressed,
    )
    return ViewInput.Pointer(
        type,
        change.position.x,
        change.position.y,
        held.foldIndexed(0) { button, all, down -> if (down) all or (1 shl button) else all },
        button?.index ?: -1,
        keyboardModifiers.held(),
        change.scrollDelta.x,
        change.scrollDelta.y,
        wheelOf(nativeEvent),
    )
}

private fun PointerKeyboardModifiers.held(): Int = modifiers(isCtrlPressed, isMetaPressed, isAltPressed, isShiftPressed, isAltGraphPressed)

private fun modifiers(control: Boolean, meta: Boolean, alt: Boolean, shift: Boolean, altGraph: Boolean): Int {
    var held = 0
    if (control) held = held or ViewModifiers.CONTROL
    if (meta) held = held or ViewModifiers.META
    if (alt) held = held or ViewModifiers.ALT
    if (shift) held = held or ViewModifiers.SHIFT
    if (altGraph) held = held or ViewModifiers.ALT_GRAPH
    return held
}

private fun KeyEvent.input(): ViewInput? {
    if (type != KeyEventType.KeyDown && type != KeyEventType.KeyUp) return null
    val held = modifiers(isCtrlPressed, isMetaPressed, isAltPressed, isShiftPressed, altGraph)
    return ViewInput.Press(key.keyCode, type == KeyEventType.KeyDown, utf16CodePoint, held)
}

/** Whether Alt Graph was held with a key. */
internal expect val KeyEvent.altGraph: Boolean

internal expect fun iconOf(name: String): PointerIcon

/** How the system turns the wheel of [nativeEvent], where that says it. */
internal expect fun wheelOf(nativeEvent: Any?): ViewInput.Wheel?
