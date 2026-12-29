package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.editor.CardActions.Companion.CSCARD
import com.isycat.cardstudio.kit.editor.CardSession
import com.isycat.compose.ditto.Choice
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.MenuButton
import com.isycat.compose.ditto.MenuEntry
import com.isycat.compose.ditto.MenuItem
import com.isycat.compose.ditto.MenuLine
import com.isycat.compose.ditto.SegmentedChoice
import com.isycat.compose.ditto.SplitButton
import com.isycat.compose.ditto.ViewBar
import com.isycat.compose.ditto.ViewBarGroup
import toolkit.ui.MenuItem as ProgramMenuItem

// What the open card's menus offer: the file and layer menus over the card, the sheet button's, and the program's own.

/**
 * What stands over the card at the top: its file menu, called what the card is, the menu that picks which of its [layers]
 * show, and [more] of the game's own. [end] stays at the right.
 */
@Composable
internal fun CardBar(
    session: CardSession<*>,
    layers: List<String>,
    modifier: Modifier = Modifier,
    more: List<ViewBarGroup> = emptyList(),
    end: @Composable RowScope.() -> Unit = {},
) {
    val title = session.editor.title
    val shown = session.editor.shownLayers.within(layers)
    val summary = shown.summary(layers)
    fun shownMenu() = listOf(MenuItem(CARD_ENTRY, checked = shown.card) { session.editor.shownLayers = shown.toggledCard() }) +
        layers.map { tag ->
            MenuItem("$tag layer", checked = tag in shown.layers) { session.editor.shownLayers = shown.toggled(tag) }
        }
    val menus = ViewBarGroup({
        listOfNotNull(
            MenuItem(title, DittoIcons.Description, submenu = { fileMenu(session) }),
            if (layers.isEmpty()) null else MenuItem(summary, KitIcons.Layers, submenu = ::shownMenu),
        )
    }) {
        MenuButton(title, DittoIcons.Description, Modifier.widthIn(max = NAME_WIDTH)) { fileMenu(session) }
        if (layers.isNotEmpty()) MenuButton(summary, KitIcons.Layers, entries = ::shownMenu)
    }
    ViewBar(listOf(menus) + more, modifier, end)
}

/** One of a few ways to see the card (a face of it), picked from [options] in the bar over the card. */
fun <T> viewChoice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit): ViewBarGroup = ViewBarGroup(
    { options.map { (value, name) -> MenuItem(name, checked = value == selected) { onSelect(value) } } },
) { SegmentedChoice(options.map { (value, name) -> Choice(value, name) }, selected, onSelect) }

private fun fileMenu(session: CardSession<*>): List<MenuEntry> {
    val actions = session.actions
    val commands = actions.commands
    val files = listOf(MenuItem("New card", DittoIcons.Add, "Ctrl+N", onClick = actions::newCard)) +
        if (commands == null) {
            emptyList()
        } else {
            listOf(
                MenuItem("Open card…", DittoIcons.FolderOpen, "Ctrl+O", onClick = commands::open),
                MenuItem("Open recent…", DittoIcons.History) { session.context.showStart() },
                MenuItem("Save", KitIcons.Save, "Ctrl+S") { commands.save(actions.tab) },
                MenuItem("Save as…", KitIcons.SaveAs, "Ctrl+Shift+S") { commands.saveAs(actions.tab) },
                MenuItem("Close card", DittoIcons.Close, "Ctrl+W") { commands.close(actions.tab) },
            )
        }
    return files + MenuLine + takingIn(session) + MenuLine + exports(session) + listOfNotNull(
        actions.sheet?.let { MenuItem("Send to sheet", KitIcons.Send, onClick = actions::sendToSheet) },
    )
}

private fun takingIn(session: CardSession<*>): List<MenuItem> = listOf(
    MenuItem("Import…", DittoIcons.Download, onClick = session.actions::importCard),
    MenuItem("Reload pictures", DittoIcons.Refresh, "Ctrl+R", onClick = session.actions::reloadPictures),
)

internal fun exports(session: CardSession<*>): List<MenuItem> {
    val actions = session.actions
    return listOf(
        MenuItem("Export PNG…", DittoIcons.Image, "Ctrl+E", onClick = actions::exportPng),
        MenuItem("Export .psd file…", KitIcons.Layers) { actions.exportLayered("psd") },
        MenuItem("Export .afphoto file…", KitIcons.Layers) { actions.exportLayered("afphoto") },
        MenuItem("Export .$CSCARD file…", DittoIcons.Description, onClick = actions::exportCardFile),
        MenuItem("Export .${actions.extension} file…", DittoIcons.Description, onClick = actions::exportCard),
    )
}

internal fun viewMenu(session: CardSession<*>): List<MenuEntry> = listOf(
    MenuItem("Zoom in", keys = "Ctrl+=", onClick = session.view::zoomIn),
    MenuItem("Zoom out", keys = "Ctrl+-", onClick = session.view::zoomOut),
    MenuItem("Fit the card", keys = "Ctrl+0", onClick = session.view::fit),
    MenuLine,
    MenuItem("Panels", keys = "Tab", checked = !session.panels.hidden) { session.panels.hidden = !session.panels.hidden },
)

/** Sends the card to the program's sheet, with the exports in its menu; the picture export where the program has no sheet. */
@Composable
internal fun SheetButton(session: CardSession<*>) {
    val actions = session.actions
    val busy = actions.busy != null
    if (actions.sheet != null) {
        SplitButton("Send to sheet", actions::sendToSheet, icon = KitIcons.Export, large = true, busy = busy) { exports(session) }
    } else {
        SplitButton("Export PNG", actions::exportPng, icon = KitIcons.Export, large = true, busy = busy) { exports(session).drop(1) }
    }
}

private val CardSession<*>.framesItem: MenuItem?
    get() = if (actions.canChooseFrames) MenuItem("Frames directory…", DittoIcons.FolderOpen, onClick = actions::chooseFrames) else null

/** What the program's own menu offers for the card, beside its New, Open and Save. */
internal fun CardSession<*>.programMenu(): List<ProgramMenuItem> {
    fun of(items: List<MenuItem>) =
        items.map { ProgramMenuItem(it.text, it.keys.ifEmpty { null }, it.icon, it.enabled, action = it.onClick) }
    return of(takingIn(this) + listOfNotNull(framesItem)) + ProgramMenuItem.SEPARATOR + of(exports(this)) +
        listOfNotNull(actions.sheet?.let { ProgramMenuItem("Send to sheet", icon = KitIcons.Send, action = actions::sendToSheet) })
}

/** The card's own shortcuts: Ctrl+R reads its pictures again, Ctrl+E exports it, Ctrl and =, - or 0 zoom. */
internal fun CardSession<*>.cardKeys(event: KeyEvent): Boolean {
    val ctrl = (event.isCtrlPressed || event.isMetaPressed) && !event.isAltPressed && !event.isShiftPressed
    if (event.type != KeyEventType.KeyDown || !ctrl) return false
    when (event.key) {
        Key.R -> actions.reloadPictures()
        Key.E -> actions.exportPng()
        Key.Equals, Key.NumPadAdd -> view.zoomIn()
        Key.Minus, Key.NumPadSubtract -> view.zoomOut()
        Key.Zero, Key.NumPad0 -> view.fit()
        else -> return false
    }
    return true
}

private val NAME_WIDTH = 280.dp
