@file:Suppress("UnusedParameter") // The page's own code reads them.
@file:OptIn(ExperimentalWasmJsInterop::class, ExperimentalComposeUiApi::class)

package com.isycat.cardstudio.modules.entry

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.isycat.cardstudio.modules.ViewPlace
import kotlinx.coroutines.CoroutineScope
import org.w3c.dom.HTMLElement
import toolkit.appshell.keys.KeyChord

/** Elements whose document closed, kept for the next one: a viewport of Compose's can't be taken down. */
private val spare = ArrayList<ModuleElement>()

internal actual fun moduleView(parent: Long, place: ViewPlace, content: @Composable () -> Unit): ModuleView =
    spare.removeLastOrNull()?.also { it.shows(content) } ?: ModuleElement(content)

internal actual fun drawnView(scope: CoroutineScope, pointer: (String) -> Unit, content: @Composable () -> Unit): DrawnView =
    throw UnsupportedOperationException("a page shows a view as an element")

/** An element of the page's, over the program's own, which places it and shows it. */
private class ModuleElement(content: @Composable () -> Unit) : ModuleView {
    private var content: (@Composable () -> Unit)? by mutableStateOf(content)

    /** Among those of every module in the page. */
    private val number = nextView()
    private val element = newElement("$VIEW$number")

    init {
        ComposeViewport(element) { this.content?.invoke() }
    }

    override val id: Long get() = number.toLong()

    fun shows(content: @Composable () -> Unit) {
        this.content = content
    }

    override fun focus() = focusIn(element)

    /** The program hears the key's own event, once Compose is done with it (module-loader). */
    override fun leaves(key: KeyChord): Boolean {
        leave(element)
        return true
    }

    override fun close() {
        content = null
        hide(element)
        spare += this
    }

    override fun lost() = close()

    private companion object {
        const val VIEW = "ditto-view-"
    }
}

private fun nextView(): Int = js("(globalThis.dittoViews = (globalThis.dittoViews || 0) + 1)")

// Beside the body, not in it: the program's own Compose may draw the body.
private fun newElement(id: String): HTMLElement = js(
    """{
    const element = document.createElement('div');
    element.id = id;
    element.style.cssText = 'position: fixed; overflow: hidden; visibility: hidden; left: 0; top: 0; width: 100px; height: 100px;';
    document.documentElement.append(element);
    return element;
}""",
)

/** Gives the keyboard to the canvas in [element], unless a field in it has it. */
private fun focusIn(element: HTMLElement): Unit = js(
    """{
    const inside = element.shadowRoot || element;
    if (document.activeElement !== element || !inside.activeElement) inside.querySelector('canvas')?.focus({ preventScroll: true });
}""",
)

private fun leave(element: HTMLElement): Unit = js("{ element.dittoLeft = true; }")

private fun hide(element: HTMLElement): Unit = js("{ element.style.visibility = 'hidden'; }")
