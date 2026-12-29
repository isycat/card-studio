package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.geometry.Offset
import com.isycat.cardstudio.kit.card.CardHitMap
import com.isycat.cardstudio.kit.editor.CardActions
import com.isycat.cardstudio.kit.editor.CardDocument
import com.isycat.cardstudio.kit.editor.CardSession
import com.isycat.cardstudio.kit.editor.PictureLayers
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Menu
import com.isycat.compose.ditto.MenuEntry
import com.isycat.compose.ditto.MenuItem
import com.isycat.compose.ditto.MenuLine

/** The menu of a right press at [at] on the card, in card units: on [field], on picture [picture], or on neither, where [scene] has them. */
internal fun <C : Any> cardMenu(
    session: CardSession<C>,
    card: CardView<C, *>,
    at: Offset,
    field: CardHitMap.Field?,
    picture: Int?,
): List<MenuEntry> {
    val on = card.onCard
    val edit = if (field == null || on == null || !on.fields.edits(field.id)) {
        null
    } else {
        val label = (on.fields.of(field.id) {} as? OnCardEdit.Panel)?.label?.replaceFirstChar(Char::lowercase)
        MenuItem(if (label == null) "Edit" else "Edit $label", DittoIcons.Edit) { on.open(field, at) }
    }
    val own = if (picture == null) emptyList() else pictureMenu(session.actions, session.editor, card.pictures, picture)
    return listOfNotNull(edit) + own + (if (edit == null && own.isEmpty()) emptyList() else listOf(MenuLine)) + anywhere(session) +
        if (picture == null) emptyList() else listOf(MenuLine, removePicture(session.actions, picture))
}

/** What the menu has wherever on the preview it opens. */
private fun anywhere(session: CardSession<*>): List<MenuEntry> {
    val actions = session.actions
    return listOfNotNull(
        MenuItem("Paste", DittoIcons.ContentPaste, "Ctrl+V", onClick = { actions.paste() }),
        MenuItem("Add picture…", KitIcons.AddPicture, onClick = actions::addPicture),
        MenuItem("Reload pictures", DittoIcons.Refresh, "Ctrl+R", onClick = actions::reloadPictures),
        MenuLine,
        actions.sheet?.let { MenuItem("Send to sheet", KitIcons.Send, onClick = actions::sendToSheet) },
        MenuItem("Export", KitIcons.Export, submenu = { exports(session) }, onClick = {}),
        MenuItem("Fit the card", keys = "Ctrl+0", onClick = session.view::fit),
    )
}

/** The menu of picture [index]'s row in the Artwork list. */
internal fun <C : Any> pictureRowMenu(
    actions: CardActions<C>,
    document: CardDocument<C>,
    pictures: PictureLayers<C>,
    index: Int,
): List<MenuEntry> = pictureMenu(actions, document, pictures, index) + MenuLine + removePicture(actions, index)

private fun removePicture(actions: CardActions<*>, index: Int) =
    MenuItem("Remove", DittoIcons.Delete, "Delete", deletes = true, onClick = { actions.removePicture(index) })

/** What can be done with picture [index] of the card, counted from the bottom of its stack. */
private fun <C : Any> pictureMenu(
    actions: CardActions<C>,
    document: CardDocument<C>,
    pictures: PictureLayers<C>,
    index: Int,
): List<MenuEntry> {
    val card = document.shown
    val source = pictures.sourceOf(card, index) ?: return emptyList()
    val store = document.pictures
    val top = pictures.count(card) - 1
    val hidden = pictures.hidden(card, index)
    return pictureFileMenu(
        actions,
        store.fileOf(source),
        store.canReload(source),
        { actions.reloadPicture(source) },
        { actions.replacePicture(index) },
    ) + listOfNotNull(
        MenuLine,
        if (pictures.canHide) {
            MenuItem(if (hidden) "Show picture" else "Hide picture", if (hidden) DittoIcons.Visibility else DittoIcons.VisibilityOff) {
                document.edit(key = "art:$index:hidden") { pictures.withHidden(it, index, !hidden) }
            }
        } else {
            null
        },
        MenuItem("Bring to front", KitIcons.Front, enabled = index < top, why = "It is in front.") { actions.movePicture(index, top) },
        MenuItem("Send to back", KitIcons.Back, enabled = index > 0, why = "It is at the back.") { actions.movePicture(index, 0) },
    )
}
