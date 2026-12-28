@file:Suppress("UnusedParameter") // The page's own code reads them.
@file:OptIn(ExperimentalWasmJsInterop::class)

package com.isycat.cardstudio.modules.loader

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.isycat.cardstudio.modules.ViewPlace
import com.isycat.editormodule.extension.LocalDocumentShown
import kotlinx.coroutines.flow.collectLatest
import org.w3c.dom.HTMLElement
import toolkit.ui.LocalPopupPlaces

/** The module's element over the program's canvas, hidden while a popup or a dialog is over it. */
@Composable
internal actual fun LoadedView(document: LoadedDocument, modifier: Modifier) {
    if (!LocalDocumentShown.current) return Box(modifier)
    val popups = LocalPopupPlaces.current
    // The canvas has the page's own pixels, whatever size the person set the interface to.
    var area by remember(document) { mutableStateOf(Rect.Zero) }
    val place by remember(document, popups) {
        derivedStateOf {
            val left = popups?.underNotices(area) ?: area
            left.takeUnless { it.isEmpty || popups?.over(area) == true }
        }
    }
    LaunchedEffect(document, popups) {
        var element = document.view as HTMLElement?
        snapshotFlow { place }.collectLatest { at ->
            val shows = element
            if (at != null) {
                val now = shows ?: element(document).also { element = it }
                document.view = now
                put(now, at.left / pixels(), at.top / pixels(), at.width / pixels(), at.height / pixels())
                document.dropStill()
                document.ask { shown(it, true) }
            } else if (shows != null) {
                document.holdStill()
                hide(shows)
                document.ask { shown(it, false) }
            }
        }
    }
    DisposableEffect(document) {
        onDispose {
            (document.view as HTMLElement?)?.let(::hide)
            document.ask { shown(it, false) }
        }
    }
    Box(modifier.onGloballyPositioned { area = it.boundsInWindow() })
}

/** The element the module makes for [document], its keys left to the program going there. */
private suspend fun element(document: LoadedDocument): HTMLElement {
    val id = document.answer { view(it, 0, ViewPlace(0, 0, 1, 1)) }
    val element = checkNotNull(elementOf("ditto-view-$id")) { "the module made no view" }
    passKeys(element)
    return element
}

private fun elementOf(id: String): HTMLElement? = js("document.getElementById(id)")

private fun pixels(): Double = js("globalThis.devicePixelRatio")

private fun put(element: HTMLElement, left: Double, top: Double, width: Double, height: Double): Unit = js(
    """{
    Object.assign(element.style, { left: left + 'px', top: top + 'px', width: width + 'px', height: height + 'px', visibility: 'visible' });
}""",
)

/** Hides [element], and gives the keyboard back to the program's canvas where it had it. */
private fun hide(element: HTMLElement): Unit = js(
    """{
    if (element.style.visibility === 'hidden') return;
    const focused = document.activeElement === element;
    element.style.visibility = 'hidden';
    if (focused) globalThis.dittoCanvas?.()?.focus({ preventScroll: true });
}""",
)

/**
 * Sends each key that [element]'s module leaves on to the program's canvas, as the page's own event. The keys that change
 * others go there as well: the program tells double taps from them.
 */
private fun passKeys(element: HTMLElement): Unit = js(
    """{
    globalThis.dittoCanvas ??= () => {
        const views = [document.body, ...document.body.querySelectorAll('*')];
        for (const view of views) {
            const canvas = view.shadowRoot?.querySelector('canvas');
            if (canvas) return canvas;
        }
        return document.body.querySelector('canvas');
    };
    if (element.dittoKeys) return;
    element.dittoKeys = true;
    const pass = (event) => {
        const left = element.dittoLeft;
        element.dittoLeft = false;
        if (!left && !['Shift', 'Control', 'Alt', 'Meta'].includes(event.key)) return;
        const copy = new KeyboardEvent(event.type, event);
        if (globalThis.dittoCanvas()?.dispatchEvent(copy) === false) event.preventDefault();
    };
    element.addEventListener('keydown', pass);
    element.addEventListener('keyup', pass);
}""",
)
