package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.editor.CardActions
import com.isycat.cardstudio.kit.editor.CardDocument
import com.isycat.cardstudio.kit.editor.PictureStack
import com.isycat.cardstudio.kit.editor.PictureStore
import com.isycat.cardstudio.kit.pictures.pictureName
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Drop
import com.isycat.compose.ditto.Icon
import com.isycat.compose.ditto.ItemList
import com.isycat.compose.ditto.ListItem
import com.isycat.compose.ditto.PanelSpec
import toolkit.files.shown
import kotlin.coroutines.CoroutineContext

/** The keys of the panels [PicturePanels] gives, for the order an editor's panels stand in. */
object PicturePanelKeys {
    const val ARTWORK = "art"
    const val PICTURE = "picture"
    const val COLOUR = "picture-colour"
    val ALL = listOf(ARTWORK, PICTURE, COLOUR)
}

/**
 * The panels for a card's picture stack: Artwork, which lists it top first and adds to it, and while a picture is picked,
 * its settings and its colour. A row is picked by pressing it (or the picture on the card), dragged to restack it, hidden
 * or shown with its eye, and removed or replaced from its menu. A game changes what's its own by extending this.
 *
 * [store] is where the card's pictures are, and [reading] where thumbnails are read (the scene thread).
 */
abstract class PicturePanels<C : Any, L>(
    protected val document: CardDocument<C>,
    protected val actions: CardActions<C>,
    private val store: PictureStore<C>,
    private val reading: CoroutineContext,
    private val stack: PictureStack<C, L>,
) {
    /** The second line of a picture's row: where it goes. */
    protected abstract fun detail(card: C, index: Int, layer: L): String

    /** A picture's name in its row; its file's name unless a game's own (an effect, a Pokédex picture). */
    protected open fun name(source: String): String = pictureFileName(source)

    /** The game's own add buttons, beside Add picture. */
    @Composable
    protected open fun AddButtons() = Unit

    /** The game's rows before the picture's place: its layer in the card. */
    @Composable
    protected open fun LayoutRows(card: C, index: Int, layer: L) = Unit

    /** The game's row for the print layers the picture goes on, before its place. */
    @Composable
    protected open fun PrintRows(card: C, index: Int, layer: L) = Unit

    /** The game's own colour rows, after the shared ones. */
    @Composable
    protected open fun ColourRows(index: Int, layer: L) = Unit

    /** Whether the game's own colour rows differ from their defaults, which [resetColourRows] puts back. */
    protected open fun colourRowsChanged(layer: L): Boolean = false

    protected open fun resetColourRows(layer: L): L = layer

    /** Changes picture [index] with [change] as one undo step per [property], so a drag is one step. */
    protected fun set(index: Int, property: String, change: (L) -> L) = document.setPicture(stack, index, property, change)

    /** The panels for [card], the card shown. */
    fun of(card: C): List<PanelSpec> {
        val layers = stack.layers(card)
        val artwork = PanelSpec(PicturePanelKeys.ARTWORK, "Artwork", actions = {
            if (layers.isNotEmpty()) {
                SmallIconButton("Reload all pictures from their files", DittoIcons.Refresh, keys = listOf("Ctrl", "R")) {
                    actions.reloadPictures()
                }
            }
        }) { Artwork(card, layers) }
        val picked = pictureIndex(document.picked)?.takeIf { it in layers.indices } ?: return listOf(artwork)
        val layer = layers[picked]
        val changed = stack.colourOf(layer) != PictureColour() || colourRowsChanged(layer)
        return listOf(
            artwork,
            // Numbered as the Artwork list shows the pictures, top first.
            PanelSpec(PicturePanelKeys.PICTURE, pictureName(picked, layers.size)) {
                LayoutRows(card, picked, layer)
                PrintRows(card, picked, layer)
                PicturePlaceSettings(stack.placeOf(layer)) { property, change ->
                    set(picked, property) { stack.placed(it, change(stack.placeOf(it))) }
                }
            },
            PanelSpec(PicturePanelKeys.COLOUR, "Colour", actions = {
                if (changed) SmallTextButton("Reset") { resetColour(picked) }
            }) {
                PictureColourSettings(stack.colourOf(layer)) { property, change ->
                    set(picked, property) { stack.coloured(it, change(stack.colourOf(it))) }
                }
                ColourRows(picked, layer)
            },
        )
    }

    private fun resetColour(index: Int) = set(index, "colour") { resetColourRows(stack.coloured(it, PictureColour())) }

    @Composable
    private fun Artwork(card: C, layers: List<L>) {
        if (layers.isEmpty()) Hint("No pictures yet")
        val picked = pictureIndex(document.picked)
        // Listed top of the stack first.
        ItemList(
            layers.indices.reversed().map { row(card, it, layers[it]) },
            picked?.takeIf { it in layers.indices },
            { index -> document.picked = index?.let { "art:$it" } },
            onHide = { index, hidden -> set(index, "hidden") { stack.withHidden(it, hidden) } },
            onRemove = actions::removePicture,
            onMove = ::restack,
            menu = { pictureRowMenu(actions, document, stack, it) },
            oneColumn = true,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Ditto.sizes.gap)) {
            AddButton("Add picture…", KitIcons.AddPicture) { actions.addPicture() }
            AddButtons()
        }
    }

    // [index] and [to] count from the bottom of the stack, and the list from its top: before a row is over it in the stack.
    private fun restack(index: Int, to: Drop<Int>) {
        val under = if (to.where == Drop.Where.Before) to.at + 1 else to.at
        actions.movePicture(index, if (index < under) under - 1 else under)
    }

    @Composable
    private fun row(card: C, index: Int, layer: L): ListItem<Int> {
        val source = stack.sourceOf(layer)
        val file = remember(source, store.version) { store.fileOf(source) }
        val missing by produceState(false, source, store.version) { value = store.missing(listOf(source)).isNotEmpty() }
        return ListItem(
            index,
            name(source),
            picture = { PictureThumbnail(store, source, THUMBNAIL, reading) },
            hidden = if (stack.canHide) stack.hiddenOf(layer) else null,
            about = if (missing) "File not found" else detail(card, index, layer),
            tip = file?.shown.orEmpty(),
            modifier = Modifier.partArea("art:$index"),
            trail = if (missing) ({ Icon(DittoIcons.Warning, "File not found", tint = Ditto.colors.error) }) else null,
        )
    }

    private companion object {
        val THUMBNAIL = 32.dp
    }
}

/** Changes picture [index] with [change] as one undo step per [property], so a slider drag is one step. */
fun <C : Any, L> CardDocument<C>.setPicture(stack: PictureStack<C, L>, index: Int, property: String, change: (L) -> L) {
    edit(key = "art:$index:$property") { stack.updated(it, index, change) }
}
