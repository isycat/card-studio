@file:OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)

package com.isycat.cardstudio.modules.loader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.isycat.editormodule.extension.EditorDocument
import com.isycat.editormodule.extension.LocalDocumentShown
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import toolkit.ui.EditorTheme
import kotlin.coroutines.ContinuationInterceptor
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** A loaded module's document in the program's window: pixel for pixel what the same content is when the program draws it itself. */
class LoadedViewTest {
    @BeforeTest
    fun start() = registerSkikoComposeImplementation()

    /** The program's window: a tab's content at [place], the tab in front or not, and something drawn over it. */
    private class Window(scope: CoroutineScope, content: @Composable (Modifier) -> Unit) {
        var place by mutableStateOf(IntOffset(17, 23))
        var size by mutableStateOf(IntSize(180, 140))
        var density by mutableStateOf(1f)
        var front by mutableStateOf(true)
        var over by mutableStateOf<Color?>(null)

        /** Where a tooltip or menu of the program is open; it [takes] the keyboard as a menu does. */
        var popup by mutableStateOf<IntOffset?>(null)
        var takes by mutableStateOf(false)
        private var time = 0L

        val scene = ImageComposeScene(WIDTH, HEIGHT, Density(1f), coroutineContext = scope.coroutineContext[ContinuationInterceptor]!!) {
            CompositionLocalProvider(LocalDensity provides Density(density)) {
                EditorTheme {
                    CompositionLocalProvider(LocalDocumentShown provides front) {
                        Box(Modifier.fillMaxSize().background(Color.Gray)) {
                            val at =
                                with(LocalDensity.current) {
                                    Modifier.absoluteOffset { place }.requiredSize(size.width.toDp(), size.height.toDp())
                                }
                            if (front) content(at)
                            over?.let { Box(Modifier.fillMaxSize().background(it)) }
                            popup?.let { corner ->
                                Popup(offset = corner, properties = PopupProperties(focusable = takes)) {
                                    Box(Modifier.requiredSize(40.dp, 20.dp).background(Color.Green))
                                }
                            }
                        }
                    }
                }
            }
        }

        fun pixels(): IntArray {
            time += 16
            val image = scene.render(time * 1_000_000)
            val info = ImageInfo(WIDTH, HEIGHT, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
            val bytes = Bitmap().run {
                allocPixels(info)
                check(image.readPixels(this))
                readPixels()!!.also { close() }
            }
            image.close()
            return IntArray(WIDTH * HEIGHT) { at ->
                (0..3).fold(0) { all, part -> all or ((bytes[at * 4 + part].toInt() and 0xff) shl (part * 8)) }
            }
        }

        /** The window's picture once it has changed no more for a while. */
        suspend fun settled(): IntArray {
            var last = pixels()
            var same = 0
            while (same < SETTLED) {
                delay(2)
                val next = pixels()
                same = if (next contentEquals last) same + 1 else 0
                last = next
            }
            return last
        }

        suspend fun press(at: Offset) {
            scene.sendPointerEvent(PointerEventType.Move, at)
            scene.sendPointerEvent(
                PointerEventType.Press,
                at,
                buttons = PointerButtons(isPrimaryPressed = true),
                button = PointerButton.Primary,
            )
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons(), button = PointerButton.Primary)
            settled()
        }

        fun type(character: Char) {
            for (type in listOf(KeyEventType.KeyDown, KeyEventType.KeyUp)) {
                scene.sendKeyEvent(KeyEvent(Key(character.uppercaseChar().code.toLong()), type, character.code))
            }
        }
    }

    /** Has the module's note in one window and the same drawn by the program itself in another go through [test]. */
    private fun shown(test: suspend (both: List<Window>, document: LoadedDocument) -> Unit) = loadedModule {
        val document = assertNotNull(type.open(program, file("a.note", "first")))
        val windows = listOf(Window(program.scope) { document.Content(it) }, Window(program.scope) { NoteContent(it) })
        test(windows, document as LoadedDocument)
        windows.forEach { it.scene.close() }
        (document as EditorDocument).close()
    }

    private suspend fun List<Window>.same(what: String) {
        val (module, program) = map { it.settled() }
        val differ = module.indices.filter { !near(module[it], program[it]) }
        assertEquals(
            emptyList(),
            differ.take(5).map {
                IntOffset(it % WIDTH, it / WIDTH)
            },
            "$what: ${differ.size} pixels differ, as ${differ.take(3).map {
                module[it].toUInt().toString(16) to program[it].toUInt().toString(16)
            }}",
        )
        assertEquals(true, module.any { it == RED }, "$what: nothing was drawn")
    }

    @Test
    fun hasThePixelsOfTheScreenAtAnyScale() = shown { both, _ ->
        for (scale in listOf(1f, 1.25f, 1.43f, 1.5f, 2f)) {
            both.forEach { it.density = scale }
            both.same("scale $scale")
        }
    }

    @Test
    fun goesWithItsTab() = shown { both, document ->
        val window = both.first()
        both.same("at first")
        val front = window.settled()
        window.front = false
        val behind = window.settled()
        assertEquals(setOf(behind.first()), behind.toSet(), "something shows of a tab that is behind")
        window.front = true
        assertContentEquals(front, window.settled())
        both.forEach { it.place = IntOffset(61, 5) }
        both.same("moved")
        both.forEach { it.size = IntSize(90, 60) }
        both.same("smaller")
        both.forEach { it.size = IntSize(210, 170) }
        both.same("larger")
        window.over = Color.Blue
        val covered = window.settled()
        assertEquals(setOf(covered.first()), covered.toSet(), "it shows through what is over it")
        assertEquals(false, document.typing)
    }

    /** A tooltip of the title bar's Close button, a menu half over the document, one inside it. */
    @Test
    fun staysWhereItIsUnderTooltipsAndMenus() = shown { both, _ ->
        val window = both.first()
        val before = window.settled()
        for (menu in listOf(false, true)) {
            for (corner in listOf(IntOffset(WIDTH - 40, 0), IntOffset(0, 10), IntOffset(170, 40), IntOffset(60, 60))) {
                both.forEach { it.takes = menu }
                both.forEach { it.popup = corner }
                both.same("popup at $corner")
                val open = window.settled()
                val beside = open.indices.filter {
                    open[it] != before[it] &&
                        (it % WIDTH !in corner.x until corner.x + 40 || it / WIDTH !in corner.y until corner.y + 20)
                }
                assertEquals(0, beside.size, "beside the popup at $corner")
                both.forEach { it.popup = null }
                assertContentEquals(before, window.settled(), "after the popup at $corner")
            }
        }
    }

    @Test
    fun goesToAnotherWindow() = loadedModule {
        val document = assertNotNull(type.open(program, file("a.note", "first")))
        val first = Window(program.scope) { document.Content(it) }
        val before = first.settled()
        first.scene.close()
        val second = Window(program.scope) { document.Content(it) }
        assertContentEquals(before, second.settled())
        second.scene.close()
        document.close()
    }

    @Test
    fun hearsTheMouseAndTheKeys() = shown { both, document ->
        val window = both.first()
        both.forEach { it.density = 1.5f }
        window.settled()
        NoteDocument.pressed.clear()
        window.press(Offset(17f + 100f, 23f + 120f))
        assertEquals(listOf(Offset(100f, 120f)), NoteDocument.pressed)
        val before = window.settled()
        // The field under the stripes and the word.
        val field = Offset(17f + 20f, 23f + 60f)
        both.forEach { it.press(field) }
        while (!document.typing) delay(1)
        both.forEach { window -> "ab".forEach(window::type) }
        val after = window.settled()
        assertEquals(false, before contentEquals after)
        window.press(Offset(17f + 100f, 23f + 120f))
    }

    /** A card's camera: its picture moves and grows, and the module paints nothing and hands nothing over for it. */
    @Test
    fun movesAPlacedPictureWithoutAnyWork() = shown { both, document ->
        NoteDocument.picture = Offset(5f, 8f) to 1f
        both.same("placed")
        val drawn = NoteDocument.drawn
        val copied = (document.view as Drawn).copied
        for (step in 1..4) {
            NoteDocument.picture = Offset(5f + step * 1.5f, 8f + step) to 1f
            both.same("panned $step")
        }
        for (step in 1..4) {
            NoteDocument.picture = Offset(5f, 8f) to 1f + step * 0.37f
            both.same("zoomed $step")
        }
        assertEquals(0, NoteDocument.drawn - drawn, "drawn")
        assertEquals(0, (document.view as Drawn).copied - copied, "bytes")
        NoteDocument.picture = null
        both.same("gone")
    }

    /**
     * The same colour but for the smoothing of a curve's edge, which is rounded otherwise in a picture painted in bands and
     * blended once more: no eye sees it.
     */
    private fun near(one: Int, other: Int) = (0..3).all { part ->
        abs((one shr (part * 8) and 0xff) - (other shr (part * 8) and 0xff)) <= ROUNDING
    }

    private companion object {
        const val ROUNDING = 12

        const val WIDTH = 260
        const val HEIGHT = 220
        const val SETTLED = 12
        const val RED = 0xffff0000.toInt()
    }
}
