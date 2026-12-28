package com.isycat.cardstudio.modules.entry

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import com.isycat.editormodule.extension.EditorDocument
import toolkit.appshell.keys.DoubleTaps
import toolkit.appshell.keys.KeyChord
import toolkit.appshell.keys.TEXT_EDITING_CHORDS
import toolkit.appshell.keys.chordOf
import toolkit.appshell.keys.tapOf
import toolkit.appshell.keys.typesText
import toolkit.ui.LocalTextFocus
import toolkit.ui.TextFocus
import kotlin.time.TimeSource

/**
 * Gives [document]'s view the keyboard as it is [pressed], and a key that nothing in it takes to the document itself
 * ([EditorDocument.keyLeft]), then to the program ([left]), in the order the editor host has them. A key a field takes
 * while it is typed in goes nowhere else.
 */
internal fun Modifier.leavesKeys(document: EditorDocument, left: (KeyChord) -> Unit, pressed: () -> Unit): Modifier = composed {
    val text = LocalTextFocus.current
    val keyboard = remember { FocusRequester() }
    val taps = remember { DoubleTaps() }
    val start = remember { TimeSource.Monotonic.markNow() }
    var within by remember { mutableStateOf(false) }
    var own by remember { mutableStateOf(false) }
    LaunchedEffect(within) { if (!within) keyboard.requestFocus() }
    pointerInput(document) {
        awaitPointerEventScope {
            while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) pressed()
        }
    }.onPreviewKeyEvent { event ->
        tapOf(taps, event, start.elapsedNow().inWholeMilliseconds)?.let(left)
        false
    }.onKeyEvent { event -> goesOn(event, document, text, left) }
        .focusRequester(keyboard)
        .onFocusChanged {
            within = it.hasFocus
            own = it.isFocused
        }
        // Never a stop of Tab's: it has the keyboard only while nothing in it has.
        .focusProperties { canFocus = own || !within }
        .focusTarget()
}

private fun goesOn(event: KeyEvent, document: EditorDocument, text: TextFocus?, left: (KeyChord) -> Unit): Boolean {
    val typing = text?.typing == true
    if (!typing && document.keyLeft(event)) return true
    val chord = chordOf(event)?.takeIf { event.type == KeyEventType.KeyDown }
    val goes = chord != null && !(typing && (chord in TEXT_EDITING_CHORDS || chord.typesText))
    if (goes) left(chord)
    return goes
}
