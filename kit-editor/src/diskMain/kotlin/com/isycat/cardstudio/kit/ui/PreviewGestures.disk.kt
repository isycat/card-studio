package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.input.pointer.PointerEvent

// A window's scroll is already in notches.
actual fun PointerEvent.wheelNotches(): Float = changes.first().scrollDelta.y

actual fun listenForWheelNotches() = Unit
