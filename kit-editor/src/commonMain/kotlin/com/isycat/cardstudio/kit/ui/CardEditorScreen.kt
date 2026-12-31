package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.editor.CardPrefs
import com.isycat.cardstudio.kit.editor.CardSession
import com.isycat.cardstudio.kit.platform.ReceivesTransfers
import com.isycat.compose.ditto.Button
import com.isycat.compose.ditto.DialogLayer
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Edge
import com.isycat.compose.ditto.Fact
import com.isycat.compose.ditto.PanelSpec
import com.isycat.compose.ditto.StatusLine
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.ViewBarGroup
import com.isycat.compose.ditto.ViewEye
import kotlinx.coroutines.flow.drop

/**
 * A card's editor: the card ([card]) filling the tab, with the game's [panels] floating over it, the card's file and layer
 * menus at the top, and what was done last, the zoom, and the way to the sheet at the foot. A part picked on the card opens
 * the panel that edits it and brings its field into view. The game's [bar] stands after the
 * menus, its [notice] at the top of the card's room, and its [dialogs] over it all.
 */
@Composable
fun <C : Any, S : Any> CardEditorScreen(
    session: CardSession<C>,
    card: CardView<C, S>,
    panels: List<PanelSpec>,
    modifier: Modifier = Modifier,
    notice: @Composable (Modifier) -> Unit = {},
    bar: List<ViewBarGroup> = emptyList(),
    dialogs: @Composable BoxScope.() -> Unit = {},
) {
    FocusRequests(session)
    LaunchedEffect(session) { snapshotFlow { session.panels.saved }.drop(1).collect { session.prefs[CardPrefs.PANELS] = it } }
    CompositionLocalProvider(LocalPartFields provides session.fields) {
        DialogLayer(modifier.fillMaxSize(), dialogs) {
            ReceivesTransfers(
                !session.actions.choosing,
                session.actions::drop,
                session.actions::paste,
                Modifier.fillMaxSize().onPreviewKeyEvent(session::hearTab),
            ) {
                val keyboard = remember { FocusRequester() }
                ViewKeys(keyboard) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        Editor(session, card, panels, maxWidth, maxHeight, notice, bar, keyboard)
                    }
                }
            }
        }
    }
}

private fun CardSession<*>.hearTab(event: KeyEvent): Boolean {
    tab.heard(event)
    return false
}

@Composable
private fun <C : Any, S : Any> BoxScope.Editor(
    session: CardSession<C>,
    card: CardView<C, S>,
    panels: List<PanelSpec>,
    width: Dp,
    height: Dp,
    notice: @Composable (Modifier) -> Unit,
    bar: List<ViewBarGroup>,
    keyboard: FocusRequester,
) {
    val places = session.panels
    val narrow = width < NARROW
    LaunchedEffect(session, narrow) { session.panelRoom.fit(narrow) }
    LaunchedEffect(session) { snapshotFlow { places.hidden }.collect { if (!it) session.panelRoom.shown() } }
    val keys = panels.map { it.key }
    fun taken(side: Edge) = if (places.docked(side, keys)) EDGE + places.width(side) + BETWEEN else 0.dp
    val left = taken(Edge.Left)
    val right = taken(Edge.Right)
    val (cardLeft, cardRight) = session.panelRoom.beside(left, right, narrow)
    val density = LocalDensity.current
    // What the notice takes of the card's room, so that it never lies over the card.
    var noticeHeight by remember { mutableIntStateOf(0) }
    SideEffect {
        session.view.room = with(density) {
            val top = CHIPS.toPx() + if (noticeHeight == 0) 0f else noticeHeight + BETWEEN.toPx()
            Rect((cardLeft + EDGE).toPx(), top, (width - cardRight - EDGE).toPx(), (height - FOOT).toPx())
        }
    }
    CardPreviewPane(session, card, keyboard, Modifier.fillMaxSize())
    val noticed = Modifier.align(Alignment.TopCenter).padding(start = left, end = right, top = CHIPS)
    Box(noticed.onSizeChanged { noticeHeight = it.height }) { notice(Modifier) }
    LaidOutInTurn {
        CardBar(
            session,
            card.layers(session.editor.shown),
            Modifier.padding(start = if (left == 0.dp) BETWEEN else left, end = right, top = EDGE),
            bar,
        ) {
            framesLoading()?.let { Text(it, style = Ditto.type.label, color = Ditto.colors.onSurfaceVariant) }
            if (places.hidden) Button(SHOW_PANELS, { places.hidden = false }, icon = DittoIcons.Visibility, keys = listOf("Tab"))
        }
    }
    LaidOutInTurn {
        EditorPanels(places, panels, PaddingValues(start = EDGE, top = EDGE, end = EDGE, bottom = FOOT))
    }
    LaidOutInTurn {
        val actions = session.actions
        val zoom = "${session.view.percent}%"
        val said = actions.busy ?: actions.said.ifEmpty { null }
        StatusLine(
            listOf(Fact(listOfNotNull(said, zoom).joinToString(" · "), tip = "100% is one exported pixel per screen pixel")),
            emptyList(),
            Modifier.align(Alignment.BottomStart),
            onView = true,
        )
        ViewEye(Modifier.align(Alignment.BottomEnd).padding(end = maxOf(right, SHEET_BUTTON), bottom = BETWEEN)) { viewMenu(session) }
        Box(Modifier.align(Alignment.BottomEnd).padding(EDGE)) { SheetButton(session) }
    }
}

/**
 * Handles the editor's focus requests (a part clicked on the card): opens the panel that edits the part, waits for its field
 * to be laid out, then scrolls to it and, when the request asks and the field takes focus, focuses it.
 */
@Composable
private fun FocusRequests(session: CardSession<*>) {
    val document = session.editor
    val fields = session.fields
    val request = document.focusRequest
    LaunchedEffect(request) {
        val part = request?.field ?: return@LaunchedEffect
        val target = fields.map.fieldOf(part)
        val focus = request.focus && fields.map.focusesOnPick(target)
        // Panels hidden for a clear view of the card stay hidden: the card itself is edited then.
        if (!session.panels.hidden) session.panels.show(fields.map.sectionOf(target))
        // A folded panel lays its fields out over the next frames.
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

/** The button over the card while its panels are hidden. */
const val SHOW_PANELS = "Show panels"

// Narrower than this, the panels would cover the card, so they are hidden until the editor is wider or the person shows them.
private val NARROW = 960.dp

private val EDGE = 10.dp
private val BETWEEN = 8.dp

// What stands along the top (the menus) and the foot (what was done, the sheet button) of the card's room.
private val CHIPS = 60.dp
private val FOOT = 66.dp
private val SHEET_BUTTON = 240.dp
