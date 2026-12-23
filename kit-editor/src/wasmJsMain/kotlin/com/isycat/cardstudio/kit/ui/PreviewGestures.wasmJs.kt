@file:OptIn(ExperimentalWasmJsInterop::class)

package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.input.pointer.PointerEvent

// Compose hands on the browser's own amounts, without saying in what. The page's wheel events say: a listener that
// hears each one before Compose does keeps it in notches (a hundred pixels, or three lines, to a notch, as the
// browsers scroll), at most one, for the event Compose is handling to read.
actual fun PointerEvent.wheelNotches(): Float = lastWheelNotches().toFloat()

actual fun listenForWheelNotches(): Unit = js(
    """{
        if (globalThis.cardstudioWheel !== undefined) return;
        globalThis.cardstudioWheel = 0;
        window.addEventListener('wheel', (e) => {
            const perNotch = e.deltaMode === 1 ? 3 : e.deltaMode === 2 ? 1 : 100;
            globalThis.cardstudioWheel = Math.max(-1, Math.min(1, e.deltaY / perNotch));
        }, { capture: true, passive: true });
    }""",
)

private fun lastWheelNotches(): Double = js("globalThis.cardstudioWheel ?? 0")
