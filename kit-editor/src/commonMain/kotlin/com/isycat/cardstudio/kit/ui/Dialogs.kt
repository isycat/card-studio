package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.editor.Problem
import com.isycat.cardstudio.kit.editor.UnsavedChoice
import com.isycat.cardstudio.kit.editor.UnsavedQuestion
import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.compose.components.LocalOnScreen

/**
 * A dialog in cardSTUDIO's style: a raised surface with a title, then [content]. Clicking outside it or Escape calls
 * [onDismiss]. It's shown only while the editor is on screen ([LocalOnScreen]): one asked for behind another tab waits.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorDialog(title: String, onDismiss: () -> Unit, width: Dp = DialogWidth, content: @Composable ColumnScope.() -> Unit) {
    if (!LocalOnScreen.current) return
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 12.dp) {
            Column(Modifier.width(width).padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 20.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                content()
            }
        }
    }
}

private val DialogWidth = 440.dp
private val RowInset = 12.dp

/** This element widened by [by] on either side, past its parent's padding. */
fun Modifier.bleed(by: Dp): Modifier = layout { measurable, constraints ->
    val extra = by.roundToPx() * 2
    val widened = constraints.copy(maxWidth = constraints.maxWidth + extra, minWidth = constraints.minWidth + extra)
    val placeable = measurable.measure(widened)
    layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
}

/** The dialog's message: a paragraph in the muted text colour. */
@Composable
fun DialogText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Asks what to do with unsaved changes before they'd be lost, as cardSTUDIO's own does. Enter saves, Escape cancels. */
@Composable
fun UnsavedChangesDialog(question: UnsavedQuestion, onAnswer: (UnsavedChoice) -> Unit) {
    EditorDialog("Save changes to ${question.title}?", onDismiss = { onAnswer(UnsavedChoice.CANCEL) }) {
        // The dialog's content is composed after the window's, so its focus is asked for from in here.
        val save = remember { FocusRequester() }
        LaunchedEffect(Unit) { save.requestFocus() }
        DialogText("Your changes will be lost if you don't save them.")
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onAnswer(UnsavedChoice.DISCARD) }) { Text("Don't save") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { onAnswer(UnsavedChoice.CANCEL) }) { Text("Cancel") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { onAnswer(UnsavedChoice.SAVE) }, Modifier.focusRequester(save)) { Text("Save") }
        }
    }
}

/** Says what went wrong, with one button to close it. */
@Composable
fun ProblemDialog(problem: Problem, onDismiss: () -> Unit) {
    EditorDialog(problem.title, onDismiss = onDismiss) {
        val ok = remember { FocusRequester() }
        LaunchedEffect(Unit) { ok.requestFocus() }
        DialogText(problem.detail)
        Spacer(Modifier.height(24.dp))
        Row {
            Spacer(Modifier.weight(1f))
            Button(onClick = onDismiss, Modifier.focusRequester(ok)) { Text("OK") }
        }
    }
}

/** The cards opened lately, to open one: the menu's Open recent. */
@Composable
fun RecentCardsDialog(recent: List<LocalFile>, onOpen: (LocalFile) -> Unit, onDismiss: () -> Unit) {
    EditorDialog("Open a recent card", onDismiss = onDismiss) {
        if (recent.isEmpty()) {
            DialogText("No cards have been opened or saved yet.")
        } else {
            // The rows' highlight reaches past the text by its padding, so the list is widened by that much to line up.
            Column(Modifier.bleed(RowInset)) { recent.forEach { RecentCard(it, inset = 0.dp) { onOpen(it) } } }
        }
        Spacer(Modifier.height(16.dp))
        Row {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    }
}
