package com.isycat.cardstudio.modules

import androidx.compose.ui.input.pointer.PointerEventType
import com.isycat.editormodule.services.MessageReader
import com.isycat.editormodule.services.MessageWriter

/** How large the program shows a view: device pixels, [density] of them to a dp before the person's interface size. */
data class ViewSize(val width: Int, val height: Int, val density: Float, val fontScale: Float)

/**
 * A view as it is drawn: rows from the top, [width] pixels each with nothing between them, each pixel four bytes, blue, green,
 * red and alpha, the colours multiplied by the alpha. They start at [address] in the process, which the program and the module
 * share.
 */
class ViewPicture(val number: Long, val address: Long, val width: Int, val height: Int)

/** Something the person did in a view. [modifiers] are the keys and locks held ([ViewModifiers]). */
sealed interface ViewInput {
    val modifiers: Int

    /**
     * The mouse or a pen: [type] is a place in [TYPES], the place is in device pixels from the view's corner, [buttons]
     * are those held, a bit for each number, and [button] is the one pressed or let go, by its number, or -1.
     */
    data class Pointer(
        val type: Int,
        val x: Float,
        val y: Float,
        val buttons: Int,
        val button: Int,
        override val modifiers: Int,
        val scrollX: Float = 0f,
        val scrollY: Float = 0f,
        val wheel: Wheel? = null,
    ) : ViewInput {
        companion object {
            val TYPES = listOf(
                PointerEventType.Press,
                PointerEventType.Release,
                PointerEventType.Move,
                PointerEventType.Enter,
                PointerEventType.Exit,
                PointerEventType.Scroll,
            )
        }
    }

    /** How the system turns a wheel: the lines of a step, whether it goes by pages, whether its steps are parts of one. */
    data class Wheel(val lines: Int, val byPage: Boolean, val precise: Boolean)

    /** A key [down] or let go: its Key's number, and the character it types, 0 for none. */
    data class Press(val key: Long, val down: Boolean, val character: Int, override val modifiers: Int) : ViewInput
}

/** The keys held with an input, a bit each. */
object ViewModifiers {
    const val CONTROL = 1
    const val META = 2
    const val ALT = 4
    const val SHIFT = 8
    const val ALT_GRAPH = 16
}

internal fun MessageWriter.size(size: ViewSize) {
    int(size.width)
    int(size.height)
    float(size.density)
    float(size.fontScale)
}

internal fun MessageReader.size() = ViewSize(int(), int(), float(), float())

internal fun MessageWriter.input(input: ViewInput) {
    boolean(input is ViewInput.Pointer)
    int(input.modifiers)
    when (input) {
        is ViewInput.Pointer -> {
            int(input.type)
            float(input.x)
            float(input.y)
            int(input.buttons)
            int(input.button)
            float(input.scrollX)
            float(input.scrollY)
            maybe(input.wheel) {
                int(it.lines)
                boolean(it.byPage)
                boolean(it.precise)
            }
        }
        is ViewInput.Press -> {
            long(input.key)
            boolean(input.down)
            int(input.character)
        }
    }
}

internal fun MessageReader.input(): ViewInput {
    val pointer = boolean()
    val modifiers = int()
    return if (pointer) {
        ViewInput.Pointer(
            int(), float(), float(), int(), int(), modifiers, float(), float(),
            maybe { ViewInput.Wheel(int(), boolean(), boolean()) },
        )
    } else {
        ViewInput.Press(long(), boolean(), int(), modifiers)
    }
}
