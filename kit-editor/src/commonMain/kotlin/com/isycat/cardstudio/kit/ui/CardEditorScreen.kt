package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.isycat.cardstudio.kit.editor.CardActions
import com.isycat.cardstudio.kit.editor.CardDocument
import com.isycat.compose.components.StatusBubbleHost

/**
 * The card editor tab: the game's [panes] for the card shown (usually [EditorPanes]), with the status bubbles over them
 * and the editor's dialogs ([EditorDialogs], then the game's own [dialogs]). A part picked in the preview opens its
 * section in [sections] and brings its field into view ([fields]).
 */
@Composable
fun <C : Any> CardEditorScreen(
    document: CardDocument<C>,
    actions: CardActions<C>,
    fields: PartFields,
    sections: SectionStates,
    dialogs: @Composable () -> Unit = {},
    panes: @Composable (card: C) -> Unit,
) {
    FocusRequests(document, fields, sections)
    CompositionLocalProvider(LocalPartFields provides fields) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            document.shown?.let { panes(it) }
            StatusBubbleHost(actions.bubbles, Modifier.align(Alignment.Center))
        }
        EditorDialogs(document, actions)
        dialogs()
    }
}

/** The dialogs [actions] asks for: unsaved changes, a problem, and the recent cards. */
@Composable
fun EditorDialogs(document: CardDocument<*>, actions: CardActions<*>) {
    actions.question?.let { UnsavedChangesDialog(it, actions::answer) }
    actions.problem?.let { ProblemDialog(it) { actions.problem = null } }
    if (actions.showingRecent) {
        RecentCardsDialog(document.prefs.recentCards, onOpen = actions::openRecent, onDismiss = { actions.showingRecent = false })
    }
}

/**
 * Handles the editor's focus requests (a part clicked in the preview): opens the section that edits the part, waits for
 * its field to be laid out, then scrolls to it and, when the request asks and the field takes focus, focuses it.
 */
@Composable
private fun FocusRequests(document: CardDocument<*>, fields: PartFields, sections: SectionStates) {
    val request = document.focusRequest
    LaunchedEffect(request) {
        val part = request?.field ?: return@LaunchedEffect
        val target = fields.map.fieldOf(part)
        val focus = request.focus && fields.map.focusesOnPick(target)
        sections.expand(fields.map.sectionOf(target))
        // A folded section lays its fields out over the next frames.
        repeat(FOCUS_FRAMES) {
            if (fields.show(target, focus)) {
                document.focusHandled()
                return@LaunchedEffect
            }
            withFrameNanos { }
        }
        document.focusHandled()
    }
}

private const val FOCUS_FRAMES = 10
