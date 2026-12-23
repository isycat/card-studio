package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.editor.CardActions
import com.isycat.cardstudio.kit.editor.CardDocument
import com.isycat.cardstudio.kit.editor.PictureStack
import com.isycat.cardstudio.kit.editor.PictureStore
import com.isycat.cardstudio.kit.pictures.pictureName
import kotlin.coroutines.CoroutineContext

/** The Artwork header's button that reads every picture from its file again. */
@Composable
fun ReloadAllPicturesButton(actions: CardActions<*>) {
    SmallIconButton("Reload all pictures from their files (Ctrl+R)", Icons.Outlined.Refresh) { actions.reloadPictures() }
}

/**
 * The card's picture stack in the side panel, top of the stack first. A row is picked by clicking it (or the picture
 * on the card), dragged to restack it, hidden or shown with its eye button, and removed or replaced from its menu. Below the list
 * is Add picture, then [settings] for the picked picture.
 *
 * - [card]: the card shown ([CardDocument.shown]).
 * - [reading]: where thumbnails are read (the scene thread).
 * - [detail]: the second line of picture `index`'s row.
 * - [name]: a picture's name in its row; by default its file's name.
 * - [rowModifier]: the modifier for picture `index`'s row, for example to mark it as that picture's part.
 * - [addButtons]: the game's own add buttons, after Add picture.
 */
@Composable
fun <C : Any, L> PictureLayersSection(
    document: CardDocument<C>,
    actions: CardActions<C>,
    store: PictureStore<C>,
    reading: CoroutineContext,
    stack: PictureStack<C, L>,
    card: C,
    detail: (index: Int, layer: L) -> String,
    name: (source: String) -> String = ::pictureFileName,
    rowModifier: @Composable (index: Int) -> Modifier = { Modifier },
    addButtons: @Composable () -> Unit = {},
    settings: @Composable (index: Int, layer: L) -> Unit,
) {
    val layers = stack.layers(card)
    val picked = pictureIndex(document.picked)?.takeIf { it in layers.indices }
    if (layers.isEmpty()) {
        Hint("No pictures yet. Add one, or drop or paste a picture onto the card.")
    } else {
        // Listed top of the stack first: the row at place p is picture n-1-p.
        val last = layers.lastIndex
        val reorder = rememberReorderState { from, to -> actions.restackPicture(last - from, from - to) }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            layers.indices.reversed().forEach { i ->
                key(i) {
                    val source = stack.sourceOf(layers[i])
                    val selected = i == picked
                    PictureRow(
                        store = store,
                        source = source,
                        name = name(source),
                        detail = detail(i, layers[i]),
                        selected = selected,
                        reorder = reorder,
                        place = last - i,
                        count = layers.size,
                        reading = reading,
                        onClick = { document.picked = if (selected) null else "art:$i" },
                        onRemove = { actions.removePicture(i) },
                        modifier = rowModifier(i),
                        dimmed = stack.hiddenOf(layers[i]),
                        shownButtons = {
                            if (stack.canHide) {
                                val hidden = stack.hiddenOf(layers[i])
                                SmallIconButton(
                                    if (hidden) "Show picture" else "Hide picture",
                                    if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                ) { document.setPicture(stack, i, "hidden") { stack.withHidden(it, !hidden) } }
                            }
                        },
                    ) { file, close ->
                        PictureFileMenu(
                            file,
                            canReload = store.canReload(source),
                            close = close,
                            onReload = { actions.reloadPicture(source) },
                            onReplace = { actions.replacePicture(i) },
                            onReveal = actions::reveal,
                            onCopyPath = actions::copyPath,
                        )
                    }
                }
            }
        }
    }
    AddButton("Add picture…", Icons.Outlined.AddPhotoAlternate) { actions.addPicture() }
    addButtons()
    if (picked != null) settings(picked, layers[picked])
}

/** Changes picture [index] with [change] as one undo step per [property], so a slider drag is one step. */
fun <C : Any, L> CardDocument<C>.setPicture(stack: PictureStack<C, L>, index: Int, property: String, change: (L) -> L) {
    edit(key = "art:$index:$property") { stack.updated(it, index, change) }
}

/**
 * The picked picture's settings: its title, the game's [layout] rows, its placement ([PicturePlaceSettings]), the
 * game's [printing] rows, a hint, then its colour ([PictureColourSettings]) with the game's [colourExtra] rows.
 * [colourExtraChanged] says whether those rows differ from their defaults, and Reset applies [resetColourExtra].
 */
@Composable
fun <C : Any, L> PictureSettings(
    document: CardDocument<C>,
    stack: PictureStack<C, L>,
    index: Int,
    layer: L,
    layout: @Composable () -> Unit = {},
    printing: @Composable () -> Unit = {},
    colourExtraChanged: Boolean = false,
    resetColourExtra: (L) -> L = { it },
    colourExtra: @Composable () -> Unit = {},
) {
    fun set(property: String, change: (L) -> L) = document.setPicture(stack, index, property, change)
    // Numbered as the Artwork list above shows the pictures, top first.
    GroupTitle(pictureName(index, document.card?.let(stack::count) ?: (index + 1)))
    layout()
    PicturePlaceSettings(stack.placeOf(layer)) { property, change -> set(property) { stack.placed(it, change(stack.placeOf(it))) } }
    printing()
    Hint("Drag the picture on the card to move it; Alt+scroll over the card resizes it.")
    PictureColourSettings(
        stack.colourOf(layer),
        change = { property, change -> set(property) { stack.coloured(it, change(stack.colourOf(it))) } },
        onReset = { set("colour") { resetColourExtra(stack.coloured(it, PictureColour())) } },
        extraChanged = colourExtraChanged,
        extra = colourExtra,
    )
}
