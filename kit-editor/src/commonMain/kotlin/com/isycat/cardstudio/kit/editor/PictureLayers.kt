package com.isycat.cardstudio.kit.editor

import com.isycat.cardstudio.cards.Card
import com.isycat.cardstudio.kit.ui.PictureColour
import com.isycat.cardstudio.kit.ui.PicturePlace
import com.isycat.cardstudio.kit.ui.PicturePlaces
import com.isycat.cardstudio.layered.PixelLayer

/**
 * A card's stack of pictures, bottom first, as [CardActions] edits it. Index `i` is the picture the editor picks as
 * `art:i`.
 */
interface PictureLayers<C> : PicturePlaces<C> {
    fun count(card: C): Int

    /** [card] with a picture for each of [sources] on top, in order. */
    fun added(card: C, sources: List<String>): C

    /** What picture [index] is read from; null where the card has none there. */
    fun sourceOf(card: C, index: Int): String?

    fun removed(card: C, index: Int): C

    fun moved(card: C, from: Int, to: Int): C

    /** [card] with picture [index] reading from [source], placed and coloured as before. */
    fun withSource(card: C, index: Int, source: String): C

    /** Whether picture [index] is hidden: left out of the preview and every export. */
    fun hidden(card: C, index: Int): Boolean

    /** [card] with picture [index] hidden or shown; as it was where its pictures can't be ([canHide]). */
    fun withHidden(card: C, index: Int, hidden: Boolean): C

    /** Whether the game stores a hidden flag per picture; when false the Artwork list shows no eye button. */
    val canHide: Boolean get() = false
}

/** A layered picture for a .psd or .afphoto export: its size in pixels and its parts, bottom first. */
class LayeredPicture(val width: Int, val height: Int, val parts: List<PixelLayer>)

/** A card as the exports draw it, fixed when the export is asked for. Each function renders on the scene thread. */
interface ExportedCard {
    /** The card as a PNG at full print size. */
    suspend fun png(): ByteArray

    /** The card's parts as named layers at full print size. */
    suspend fun layers(): LayeredPicture

    /** What the card prints on each of the printer's layers. */
    suspend fun printed(): Card
}

/**
 * [PictureLayers] for a card that keeps its pictures as a list of [L], bottom first. A game gives the list ([layers],
 * [withLayers]) and how one picture is read and changed; the stack operations follow from those.
 */
@Suppress("TooManyFunctions") // The stack operations of PictureLayers, each a line or two over the game's own.
abstract class PictureStack<C, L> : PictureLayers<C> {
    abstract fun layers(card: C): List<L>

    abstract fun withLayers(card: C, layers: List<L>): C

    /** A new picture reading from [source], with default placement and colour. */
    abstract fun new(source: String): L

    abstract fun sourceOf(layer: L): String

    abstract fun withSource(layer: L, source: String): L

    abstract fun placeOf(layer: L): PicturePlace

    abstract fun placed(layer: L, place: PicturePlace): L

    abstract fun colourOf(layer: L): PictureColour

    abstract fun coloured(layer: L, colour: PictureColour): L

    /** Whether [layer] is hidden: left out of the preview and every export. */
    open fun hiddenOf(layer: L): Boolean = false

    open fun withHidden(layer: L, hidden: Boolean): L = layer

    /** [card] with picture [index] changed by [change]. */
    fun updated(card: C, index: Int, change: (L) -> L): C =
        withLayers(card, layers(card).mapIndexed { i, layer -> if (i == index) change(layer) else layer })

    final override fun count(card: C): Int = layers(card).size

    final override fun sourceOf(card: C, index: Int): String? = layers(card).getOrNull(index)?.let(::sourceOf)

    final override fun added(card: C, sources: List<String>): C = withLayers(card, layers(card) + sources.map(::new))

    final override fun removed(card: C, index: Int): C = withLayers(card, layers(card).filterIndexed { i, _ -> i != index })

    final override fun moved(card: C, from: Int, to: Int): C = withLayers(card, layers(card).moved(from, to))

    final override fun withSource(card: C, index: Int, source: String): C = updated(card, index) { withSource(it, source) }

    final override fun hidden(card: C, index: Int): Boolean = layers(card).getOrNull(index)?.let(::hiddenOf) == true

    final override fun withHidden(card: C, index: Int, hidden: Boolean): C = updated(card, index) { withHidden(it, hidden) }

    final override fun placeOf(card: C, index: Int): PicturePlace? = layers(card).getOrNull(index)?.let(::placeOf)

    final override fun placed(card: C, index: Int, place: PicturePlace): C = updated(card, index) { placed(it, place) }
}

/** This list with the one at [from] at [to] instead. */
fun <T> List<T>.moved(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }
