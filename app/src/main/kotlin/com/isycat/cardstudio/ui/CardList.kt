package com.isycat.cardstudio.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Grain
import androidx.compose.material.icons.outlined.Height
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.Card
import com.isycat.cardstudio.CardLayer
import com.isycat.cardstudio.core.AppliedSettings
import com.isycat.cardstudio.core.LayerSettings
import com.isycat.cardstudio.core.LayerTag
import com.isycat.compose.components.HoverTooltip
import com.isycat.compose.components.ScrollHints
import com.isycat.compose.components.clearFocusOnPress
import com.isycat.compose.components.middleDragScroll
import com.isycat.compose.components.scrollKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun CardList(state: AppState, actions: Actions, modifier: Modifier = Modifier) {
    // Images dropped on the list, but not on a card in it, become new cards.
    // A click anywhere in the list takes focus out of the side panel's fields.
    Column(modifier.fileDropTarget(actions::drop).clearFocusOnPress()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val all = state.cards.isNotEmpty() && state.selected.size == state.cards.size
            Checkbox(
                checked = all,
                onCheckedChange = { if (it) state.selectAll() else state.clearSelection() },
                enabled = state.cards.isNotEmpty(),
            )
            SectionTitle("Cards (${state.cards.size})")
            HoverTooltip(tooltip = { Tooltip("Add card images or .cscard cards (or drop or paste them anywhere)") }) {
                IconButton(onClick = actions::addFromFiles) { Icon(Icons.Default.Add, "Add images or cards") }
            }
            Box(Modifier.weight(1f))
            RemoveSelectedButton(state.selected.size) { state.removeCards(state.selected) }
        }
        if (state.cards.isEmpty()) {
            Placeholder("Drop or paste card images or cards here")
            return
        }
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val reorder = remember(listState) { CardReorder(listState, scope) { from, to -> state.moveCardTo(from, to) } }
        // The box must fill the width itself: the list only matches its size, and the scroll hints that would
        // otherwise widen it disappear once every card fits, which left the list zero pixels wide.
        // The box takes a middle-drag before the cards in it, so dragging scrolls from anywhere, handles included.
        Box(Modifier.weight(1f).fillMaxWidth().scrollKeys(listState).middleDragScroll(listState)) {
            LazyColumn(
                Modifier.matchParentSize(),
                state = listState,
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(state.cards, key = { _, card -> card.id }) { index, card ->
                    val dragging = reorder.key == card.id
                    val placement =
                        if (dragging) {
                            Modifier.zIndex(1f).graphicsLayer { translationY = reorder.offset }
                        } else {
                            Modifier.animateItem()
                        }
                    CardRow(index, card, state, actions, reorder, dragging, placement)
                }
            }
            ScrollHints(listState, fadeColor = MaterialTheme.colorScheme.background)
        }
    }
}

/**
 * A card being dragged up or down the list by its header. The card swaps places with a neighbour as soon as its middle
 * passes into it, so the list is always in the order it will be dropped in; [offset] keeps it under the pointer.
 */
private class CardReorder(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val onMove: (from: Int, to: Int) -> Unit,
) {
    var key by mutableStateOf<Long?>(null)
        private set
    private var startOffset = 0
    private var delta by mutableFloatStateOf(0f)

    private val current get() = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    /** How far the dragged card is drawn from where the list has placed it. */
    val offset: Float get() = current?.let { startOffset + delta - it.offset } ?: 0f

    fun start(cardId: Long) {
        key = cardId
        startOffset = current?.offset ?: 0
        delta = 0f
    }

    fun drag(dy: Float) {
        delta += dy
        val item = current ?: return
        val top = startOffset + delta
        val middle = (top + item.size / 2f).roundToInt()
        val target = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key != key && middle in it.offset..(it.offset + it.size) }
        if (target != null) {
            // The list keeps its first visible item in place; when that's one of the two moving, pin the scroll so
            // the swap doesn't scroll the list along with it.
            if (item.index == list.firstVisibleItemIndex || target.index == list.firstVisibleItemIndex) {
                val (index, offset) = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
                scope.launch { list.scrollToItem(index, offset) }
            }
            onMove(item.index, target.index)
        }
        // Dragged against the top or bottom edge: scroll so the cards beyond come into reach.
        val info = list.layoutInfo
        val overshoot =
            when {
                top < info.viewportStartOffset -> top - info.viewportStartOffset
                top + item.size > info.viewportEndOffset -> top + item.size - info.viewportEndOffset
                else -> 0f
            }
        if (overshoot != 0f) scope.launch { list.scrollBy(overshoot * EDGE_SCROLL) }
    }

    fun end() {
        key = null
        delta = 0f
    }

    private companion object {
        const val EDGE_SCROLL = 0.3f
    }
}

@Composable
private fun CardRow(
    index: Int,
    card: Card,
    state: AppState,
    actions: Actions,
    reorder: CardReorder,
    dragging: Boolean,
    modifier: Modifier = Modifier,
) {
    var menuAt by remember { mutableStateOf<Offset?>(null) }
    ElevatedCard(
        modifier.fillMaxWidth().fileDropTarget { actions.dropLayer(card.id, it) }.onRightClick { menuAt = it },
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = if (dragging) 8.dp else 1.dp),
    ) {
        Box {
            CardContent(index, card, state, actions, reorder)
            ContextMenu(menuAt, onDismiss = { menuAt = null }) { CardMenuItems(card, state, actions) { menuAt = null } }
        }
    }
}

@Composable
private fun CardContent(index: Int, card: Card, state: AppState, actions: Actions, reorder: CardReorder) {
    Column(Modifier.padding(8.dp)) {
        Row(
            Modifier.pointerInput(card.id) {
                // The card passes each card on its way, but one drag is one step for undo.
                detectDragGestures(
                    onDragStart = {
                        state.beginStep("Move card")
                        reorder.start(card.id)
                    },
                    onDragEnd = {
                        reorder.end()
                        state.endStep()
                    },
                    onDragCancel = {
                        reorder.end()
                        state.endStep()
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        reorder.drag(amount.y)
                    },
                )
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HoverTooltip(tooltip = { Tooltip("Drag to reorder cards") }) {
                Icon(Icons.Default.DragIndicator, "Drag to reorder", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Checkbox(checked = card.id in state.selected, onCheckedChange = { state.toggleSelected(card.id) })
            Text("Card ${index + 1}", style = MaterialTheme.typography.titleSmall)
            Box(Modifier.weight(1f))
            HoverTooltip(tooltip = { Tooltip("Add a layer from a file (or drop one on this card)") }) {
                IconButton(onClick = { actions.addLayerFromFile(card.id) }) { Icon(Icons.Default.AddPhotoAlternate, "Add layer") }
            }
            CardMenu(card, state, actions)
        }
        LayerRow(card, state, actions)
    }
}

@Composable
private fun CardMenu(card: Card, state: AppState, actions: Actions) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, "More") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { CardMenuItems(card, state, actions) { open = false } }
    }
}

/** What can be done to one card; shown by its ⋮ button and when it's right-clicked in the list or on the sheet. */
@Composable
fun CardMenuItems(card: Card, state: AppState, actions: Actions, close: () -> Unit) {
    val index = state.cards.indexOfFirst { it.id == card.id }
    // The card's own file, where a plugin tab made it: opened there for editing.
    val cardFile = actions.cardFileOf(card)
    MenuItem("Edit card", close, enabled = cardFile != null) { cardFile?.let(actions::editSource) }
    MenuItem("Reload card", close, enabled = card.layers.any { it.image.canReload }) { actions.reload(setOf(card.id)) }
    MenuItem("Add layer from file…", close) { actions.addLayerFromFile(card.id) }
    MenuItem("Paste as new layer", close) { actions.pasteLayer(card.id) }
    MenuItem("Duplicate card", close) { state.duplicateCard(card.id) }
    val exporting = if (card.id in state.selected) state.selected.size else 1
    MenuItem(
        if (exporting ==
            1
        ) {
            "Export card…"
        } else {
            "Export $exporting cards…"
        },
        close,
        enabled = actions.busy == null,
    ) { actions.exportCard(card) }
    MenuItem("Move up", close, enabled = index > 0) { state.moveCard(card.id, -1) }
    MenuItem("Move down", close, enabled = index < state.cards.lastIndex) { state.moveCard(card.id, 1) }
    MenuItem("Remove card", close) { state.removeCards(setOf(card.id)) }
}

private val TileWidth = 84.dp
private val TileGap = 8.dp

/**
 * A layer being dragged along its card's row: where it started, how far it has moved, and the places it can go: among
 * the card's images of its tag.
 */
private data class LayerDrag(val from: Int, val offsetPx: Float, val range: IntRange) {
    fun target(slotPx: Float) = (from + (offsetPx / slotPx).roundToInt()).coerceIn(range)

    /** How far tile [index] moves aside to open a gap where the dragged tile would land. */
    fun shiftFor(index: Int, slotPx: Float): Float {
        val target = target(slotPx)
        return when {
            index in (from + 1)..target -> -slotPx
            index in target until from -> slotPx
            else -> 0f
        }
    }
}

/**
 * The card's images, left to right in the order they stack, bottom first: by their tags' order, and among images of
 * one tag, in the order they're merged. Drag one sideways to move it among its tag's images; while it's dragged it's
 * drawn by the window's [DragGhost], so the row and card don't clip it.
 */
@Composable
private fun LayerRow(card: Card, state: AppState, actions: Actions) {
    val ghost = LocalDragGhost.current
    val slotPx = with(LocalDensity.current) { (TileWidth + TileGap).toPx() }
    var drag by remember(card.id) { mutableStateOf<LayerDrag?>(null) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(TileGap)) {
        card.layers.forEachIndexed { index, layer ->
            key(index) {
                var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
                val dragging = drag?.from == index
                val shift by animateFloatAsState(drag?.shiftFor(index, slotPx) ?: 0f, label = "layerShift")
                LayerTile(
                    card,
                    index,
                    layer,
                    state,
                    actions,
                    interactive = drag == null,
                    modifier =
                    Modifier
                        .onGloballyPositioned { coordinates = it }
                        .graphicsLayer {
                            translationX = shift
                            // The ghost stands in for the dragged tile; its slot stays as the gap it came from.
                            alpha = if (dragging) 0f else 1f
                        }.pointerInput(card, index) {
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    drag = LayerDrag(index, 0f, state.sameTagRange(card, index) ?: index..index)
                                    ghost.show(coordinates) {
                                        LayerTile(card, index, layer, state, actions, interactive = false, lifted = true)
                                    }
                                },
                                onDragCancel = {
                                    drag = null
                                    ghost.hide()
                                },
                                onDragEnd = {
                                    val target = drag?.target(slotPx) ?: index
                                    drag = null
                                    ghost.hide()
                                    if (target != index) state.moveLayer(card.id, index, target - index)
                                },
                                onHorizontalDrag = { change, amount ->
                                    change.consume()
                                    val moved = (drag?.offsetPx ?: 0f) + amount
                                    drag = drag?.copy(offsetPx = moved)
                                    ghost.moveTo(Offset(moved, 0f))
                                },
                            )
                        },
                )
            }
        }
    }
}

/** One image of a card: thumbnail, tag pill and file name. Not [interactive] while it's being dragged. */
@Composable
private fun LayerTile(
    card: Card,
    layerIndex: Int,
    layer: CardLayer,
    state: AppState,
    actions: Actions,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    lifted: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    Surface(
        modifier.width(TileWidth),
        color = if (lifted) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
        shape = MaterialTheme.shapes.small,
        shadowElevation = if (lifted) 8.dp else 0.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box {
                val thumbnail =
                    @Composable {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(layer.size.widthPx.toFloat() / layer.size.heightPx)
                                .then(if (interactive) Modifier.clickable { open = true } else Modifier),
                        ) {
                            PreviewImage(layer.image.image, Modifier.matchParentSize())
                            SettingsBadges(layer, state.applied(layer), Modifier.align(Alignment.TopEnd).padding(3.dp))
                            if (layer.image.missing) {
                                Text(
                                    "Missing",
                                    Modifier.align(Alignment.Center),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                if (interactive) {
                    val tip = if (card.layers.count { it.tag == layer.tag } >
                        1
                    ) {
                        "Drag sideways to reorder, click for options"
                    } else {
                        "Click for options"
                    }
                    HoverTooltip(tooltip = { Tooltip(tip) }) { thumbnail() }
                } else {
                    thumbnail()
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    val close = { open = false }
                    val range = state.sameTagRange(card, layerIndex) ?: layerIndex..layerIndex
                    MenuItem("Layer settings…", close) { state.selectOnly(card.id) }
                    MenuItem("Move left", close, enabled = layerIndex > range.first) { state.moveLayer(card.id, layerIndex, -1) }
                    MenuItem("Move right", close, enabled = layerIndex < range.last) { state.moveLayer(card.id, layerIndex, 1) }
                    MenuItem("Reload image", close, enabled = layer.image.canReload) { actions.reload(setOf(card.id), layerIndex) }
                    val file = layer.image.file
                    val url = layer.image.url
                    MenuItem(
                        if (file != null &&
                            actions.toolFor(file) != null
                        ) {
                            "Edit card"
                        } else {
                            "Open file"
                        },
                        close,
                        enabled = file != null,
                    ) {
                        file?.let(actions::editSource)
                    }
                    MenuItem("Show in folder", close, enabled = file != null) { file?.let(actions::reveal) }
                    if (url != null) {
                        MenuItem("Copy address", close) { actions.copyAddress(url) }
                    } else {
                        MenuItem("Copy path", close, enabled = file != null) { file?.let(actions::copyPath) }
                    }
                    MenuItem("Remove layer", close) { state.removeLayer(card.id, layerIndex) }
                }
            }
            TagPill(
                layer.tag,
                tooltip = if (!interactive) {
                    null
                } else if (layer.tagSetByUser) {
                    "Set by you, click to change"
                } else {
                    "Detected from the image, click to change"
                },
                tags = state.tags,
                // Making a tag from the pill also puts this layer on it, as one step for undo.
                onCreate = { name ->
                    state.step("Tag image as $name") { state.createTag(name)?.also { state.setTag(card.id, layerIndex, it) } }
                },
                onChange = if (interactive) ({ state.setTag(card.id, layerIndex, it) }) else null,
            )
            // The name fits the tile; the full path shows on hover, and in the side panel while the card is selected.
            HoverTooltip(tooltip = { Tooltip(layer.image.sourceText) }) {
                Text(
                    layer.image.source.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A bin that removes the selected cards, showing how many when it's more than one; dimmed while none are selected. */
@Composable
private fun RemoveSelectedButton(count: Int, onClick: () -> Unit) {
    val label = if (count == 1) "Remove the selected card" else "Remove the $count selected cards"
    HoverTooltip(tooltip = { Tooltip(if (count == 0) "Select cards to remove them" else label) }) {
        IconButton(onClick = onClick, enabled = count > 0, modifier = Modifier.testTag("remove-selected")) {
            BadgedBox(
                badge = {
                    if (count > 1) {
                        Badge(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                            Text("$count")
                        }
                    }
                },
            ) { Icon(Icons.Outlined.Delete, label) }
        }
    }
}

/**
 * Small marks on a layer's thumbnail for how it's processed as it prints ([settings], its own over its tag's): its
 * opacity when it's under 100%, dots when it's dithered, and a depth map's height when it isn't the default.
 */
@Composable
private fun SettingsBadges(layer: CardLayer, settings: AppliedSettings, modifier: Modifier = Modifier) {
    val marks =
        listOfNotNull(
            settings.opacity.takeIf { it < 1.0 }?.let { Icons.Outlined.Opacity to "${(it * PERCENT).roundToInt()}%" },
            (Icons.Outlined.Grain to "").takeIf { settings.dither },
            settings.depthMm.takeIf { layer.tag == LayerTag.DEPTH && it != LayerSettings.DEFAULT_DEPTH_MM }?.let {
                Icons.Outlined.Height to
                    it.plain()
            },
        )
    if (marks.isEmpty()) return
    Surface(
        modifier,
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = OVERLAY_ALPHA),
    ) {
        Row(Modifier.padding(horizontal = 3.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            marks.forEach { (icon, text) ->
                Icon(icon, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurface)
                if (text.isNotEmpty()) Text(text, Modifier.padding(start = 1.dp, end = 2.dp), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private const val PERCENT = 100
