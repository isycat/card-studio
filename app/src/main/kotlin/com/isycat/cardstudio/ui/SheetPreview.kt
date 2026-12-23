package com.isycat.cardstudio.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.Card
import com.isycat.cardstudio.CardLayer
import com.isycat.cardstudio.core.CardArea
import com.isycat.cardstudio.core.Fill
import com.isycat.cardstudio.core.LayerSettings
import com.isycat.cardstudio.core.LayerTag
import com.isycat.cardstudio.core.Layout
import com.isycat.cardstudio.core.Placement
import com.isycat.cardstudio.core.Processing
import com.isycat.cardstudio.core.areas
import com.isycat.cardstudio.shell.ViewportBackground
import com.isycat.compose.components.HoverTooltip
import com.isycat.compose.components.ScrollKeyTarget
import com.isycat.compose.components.clearFocusOnPress
import com.isycat.compose.components.onMiddleDrag
import com.isycat.compose.components.scrollKeys
import toolkit.appshell.keys.KeyDeclaration
import java.awt.image.BufferedImage
import kotlin.math.pow
import kotlin.math.roundToInt

private val GreyPaper = Color(0xFF8C8C8C)

/** How far towards black the paper goes while White is the only layer shown. */
private const val WHITE_ONLY_DIMMING = 0.85f

/** The paper the preview is drawn on; white layers only show up on a darker one. */
private enum class Paper(val label: String, val color: Color) {
    WHITE("White paper", Color.White),
    GREY("Grey paper", GreyPaper),
    BLACK("Black paper", Color.Black),
}

/** A card being dragged across the sheet: which one, where the pointer took hold of it, and where the pointer is. */
private data class CardDrag(val cardIndex: Int, val grab: Offset, val pointer: Offset)

/** An open right-click menu: where, and the card it was opened on, if any. */
private data class SheetMenu(val at: Offset, val cardId: Long?)

/** Everything one page of the sheet is drawn from, so the preview and its minimap draw the same thing. */
@Suppress("LongParameterList") // One snapshot of the page, taken where the state is read.
private class SheetPicture(
    val pageSize: Size,
    val paper: Color,
    val layout: Layout?,
    val page: Int,
    val cards: List<Card>,
    val shown: (LayerTag) -> Boolean,
    val fill: Fill?,
    /** The project's settings for each tag, which images follow where they don't have their own. */
    val tagSettings: Map<LayerTag, LayerSettings>,
    /** The tallest depth map's height, which the others are darkened against. */
    val tallestDepthMm: Double?,
) {
    /** Where each card on the page prints, and how far its edges are filled out. */
    val areas: List<CardArea> = layout?.areas(cards.map { it.sheetCard }, page, fill).orEmpty()

    /** What's done to [layer]'s image as it prints. */
    fun processing(layer: CardLayer): Processing = layer.processing(tagSettings, tallestDepthMm)
}

/**
 * The printed sheet, one page at a time, with the chosen tags stacked in each card's order. Scroll to zoom, drag the
 * paper (or middle-drag anywhere) to pan, drag a card onto another slot to move it there, click a card to select it.
 * When zoomed in past the page's edges, a minimap shows where the view is.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SheetPreview(state: AppState, actions: Actions, view: SheetView, modifier: Modifier = Modifier) {
    var visibility by remember { mutableStateOf(mapOf<LayerTag, Boolean>()) }
    var pageChoice by remember { mutableIntStateOf(0) }
    var paper by remember { mutableStateOf(Paper.WHITE) }
    var drag by remember { mutableStateOf<CardDrag?>(null) }
    var menu by remember { mutableStateOf<SheetMenu?>(null) }
    val marginPx = with(LocalDensity.current) { 24.dp.toPx() }
    var pointer by remember { mutableStateOf<Offset?>(null) }
    // Room kept clear of the page when it's fitted: the rulers run along the top and left, the layer chips float above
    // the page and the zoom bar below it.
    val rulerPx = with(LocalDensity.current) { RulerSize.toPx() }
    val topReservePx = with(LocalDensity.current) { 32.dp.toPx() } + rulerPx
    val reservePx = with(LocalDensity.current) { 48.dp.toPx() }

    val layout = state.layout?.takeIf { it.fits }
    val pages = layout?.pageCount ?: 0
    val page = pageChoice.coerceIn(0, (pages - 1).coerceAtLeast(0))
    val frame = state.frame
    val pageSize = Size(frame.widthPx.toFloat(), frame.heightPx.toFloat())
    fun shown(tag: LayerTag) = visibility[tag] ?: !tag.isMask

    // White ink is lost on light paper, so while it's the only layer showing, the paper is dimmed right down.
    val whiteOnly = state.usedTags.filter(::shown) == listOf(LayerTag.WHITE)
    val paperColor = if (whiteOnly) lerp(paper.color, Color.Black, WHITE_ONLY_DIMMING) else paper.color
    val picture =
        SheetPicture(pageSize, paperColor, layout, page, state.cards, ::shown, state.fill, state.tagSettings, state.tallestDepthMm)

    SideEffect {
        view.page = pageSize
        view.marginPx = marginPx
        view.leftReservePx = rulerPx
        view.topReservePx = topReservePx
        view.bottomReservePx = reservePx
    }
    LaunchedEffect(view.size, pageSize, view.fitting) { if (view.fitting) view.fit() }

    val currentLayout by rememberUpdatedState(layout)
    val currentPage by rememberUpdatedState(page)

    // Cards drawn later sit on top where they overlap, so the last one under the pointer is the one hit.
    fun placementAt(point: Offset, area: Layout.(Placement, Card) -> Rect): Placement? = currentLayout?.let { l ->
        val sheet = view.toSheet(point)
        l.placements.lastOrNull { p ->
            p.page == currentPage && state.cards.getOrNull(p.cardIndex)?.let { l.area(p, it).contains(sheet) } == true
        }
    }

    /** The card whose image is under [point]; the empty part of a smaller card's slot doesn't count. */
    fun cardAt(point: Offset): Placement? = placementAt(point) { p, card -> cardRect(p, card) }

    /** The slot under [point], a roomier target for dropping a dragged card. */
    fun slotAt(point: Offset): Placement? = placementAt(point) { p, _ -> slotRect(p) }

    /** What a measurement snaps to: the page, and each card on it where it prints. */
    fun snapTargets(): SnapTargets {
        val l = currentLayout
        val cards = l?.placements?.filter {
            it.page == currentPage
        }?.mapNotNull { p -> state.cards.getOrNull(p.cardIndex)?.let { l.cardRect(p, it) } }
        return SnapTargets(listOf(Rect(Offset.Zero, pageSize)) + cards.orEmpty())
    }
    LaunchedEffect(page) { view.measure.clear() }
    val measurer = rememberTextMeasurer()
    val measureLabel = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurface)

    // Page Up and Page Down glide the sheet by most of the view's height; Home and End go to the page's top and bottom.
    val pageKeys =
        remember(view) {
            ScrollKeyTarget(
                page = { view.size.height * PAGE_SHARE },
                scrollBy = { glide(view, it) },
                toStart = { glide(view, view.distanceToEdge(bottom = false)) },
                toEnd = { glide(view, view.distanceToEdge(bottom = true)) },
            )
        }

    Box(
        modifier
            // A middle-drag pans from anywhere on the sheet, cards and floating controls included.
            .onMiddleDrag(view::pan)
            .scrollKeys(pageKeys)
            .fileDropTarget(actions::drop)
            .clearFocusOnPress()
            .testTag("sheet")
            .clipToBounds()
            .background(ViewportBackground)
            .onSizeChanged { view.size = it }
            .onPointerEvent(PointerEventType.Move) { pointer = it.changes.first().position }
            .onPointerEvent(PointerEventType.Exit) { pointer = null }
            .onPointerEvent(PointerEventType.Scroll) { event ->
                val change = event.changes.first()
                view.zoom(SheetView.WHEEL_STEP.pow(-change.scrollDelta.y), change.position)
            }.pointerInput(Unit) {
                // A click selects the card under it; a right-click opens the menu for that card and the sheet.
                awaitEachGesture {
                    val click = awaitClick() ?: return@awaitEachGesture
                    val card = cardAt(click.position)?.let { state.cards.getOrNull(it.cardIndex) }
                    when {
                        click.secondary -> menu = SheetMenu(click.position, card?.id)
                        card != null -> state.toggleSelected(card.id)
                        else -> state.clearSelection()
                    }
                }
            }.pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { start ->
                        drag = cardAt(start)?.let { CardDrag(it.cardIndex, start - view.toScreen(it.offset), start) }
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        val current = drag
                        if (current != null) drag = current.copy(pointer = current.pointer + amount) else view.pan(amount)
                    },
                    onDragEnd = {
                        drag?.let { d -> slotAt(d.pointer)?.let { state.moveCardTo(d.cardIndex, it.cardIndex) } }
                        drag = null
                    },
                    onDragCancel = { drag = null },
                )
            }.measuring(view.measure, view, ::snapTargets),
    ) {
        val accent = MaterialTheme.colorScheme.primary
        val selectionShade = MaterialTheme.colorScheme.onPrimary
        val labelBacking = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = OVERLAY_ALPHA)
        Canvas(Modifier.fillMaxSize()) {
            val s = view.scale
            drawSheet(picture, view.origin, s, faded = drag?.cardIndex)
            if (layout == null) return@Canvas
            layout.placements.filter { it.page == page }.forEach { placement ->
                val card = state.cards.getOrNull(placement.cardIndex) ?: return@forEach
                if (card.id in state.selected) drawSelection(layout.cardRect(placement, card), view, accent, selectionShade)
            }
            drag?.let { d ->
                slotAt(d.pointer)?.takeIf { it.cardIndex != d.cardIndex }?.let { target ->
                    val slot = layout.slotRect(target)
                    drawRect(accent, view.toScreen(slot.topLeft), slot.size * s, style = Stroke(3.dp.toPx()))
                }
                val from = layout.placements.firstOrNull { it.cardIndex == d.cardIndex }
                state.cards.getOrNull(d.cardIndex)?.takeIf { from != null }?.let {
                    drawCard(
                        it,
                        layout,
                        checkNotNull(from),
                        d.pointer - d.grab,
                        s,
                        picture.shown,
                        alpha = DRAGGED_ALPHA,
                        processing = picture::processing,
                    )
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            drawMeasurement(view.measure, view, accent, Color.Black.copy(alpha = HALO_ALPHA), labelBacking, measurer, measureLabel)
        }
        Rulers(view, pointer)
        val problem = state.layout?.problem
        when {
            state.cards.isEmpty() -> EmptySheet(actions, state.projectFile)
            problem != null -> Notice(problem, error = true)
        }
        // The minimap stands on the zoom bar, so the two never overlap however narrow the preview gets.
        Column(Modifier.align(Alignment.BottomEnd).padding(12.dp), horizontalAlignment = Alignment.End) {
            MinimapOverlay(view, picture, Modifier.padding(bottom = 8.dp))
            ZoomBar(view, actions.keyLabel, paper, dimmed = whiteOnly, onPaper = { paper = it })
        }
        LayerBar(
            state,
            pages,
            page,
            ::shown,
            onToggle = { visibility = visibility + (it to !shown(it)) },
            onPage = { pageChoice = it },
            Modifier.align(Alignment.TopStart).padding(start = RulerSize, top = RulerSize),
        )
        ContextMenu(menu?.at, onDismiss = { menu = null }) {
            val close = { menu = null }
            val index = state.cards.indexOfFirst { it.id == menu?.cardId }
            if (index >= 0) {
                MenuHeading("Card ${index + 1}")
                CardMenuItems(state.cards[index], state, actions, close)
                HorizontalDivider()
                MenuHeading("Sheet")
            }
            MenuItem("Add images…", close, action = actions::addFromFiles)
            MenuItem("Paste", close, action = actions::paste)
            MenuItem("Reload all", close, enabled = state.cards.isNotEmpty(), action = actions::reloadAll)
            MenuItem("Reload selected", close, enabled = state.selected.isNotEmpty(), action = actions::reloadSelected)
        }
    }
}

/** The minimap, faded in while the page is zoomed past the view's edges. */
@Composable
private fun MinimapOverlay(view: SheetView, picture: SheetPicture, modifier: Modifier) {
    AnimatedVisibility(view.cropped, modifier, enter = fadeIn(), exit = fadeOut()) {
        Minimap(view) { origin, scale -> drawSheet(picture, origin, scale) }
    }
}

/**
 * Chips choosing which tags the preview stacks, and which page it shows when cards overflow one. They float over the
 * top of the sheet with nothing behind them but their own translucent fill.
 */
@Composable
private fun LayerBar(
    state: AppState,
    pages: Int,
    page: Int,
    shown: (LayerTag) -> Boolean,
    onToggle: (LayerTag) -> Unit,
    onPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Tinted glass: a light dark backing, enough to lift the chips off busy art and white paper while the sheet still
    // shows through, with a pale outline and shadowed labels. Shown layers take the accent over the same backing.
    val colors = MaterialTheme.colorScheme
    val backing = colors.surfaceContainerHigh.copy(alpha = GLASS_ALPHA)
    val chipColors =
        FilterChipDefaults.filterChipColors(
            containerColor = backing,
            labelColor = Color.White.copy(alpha = GLASS_DIM_TEXT_ALPHA),
            selectedContainerColor = colors.primary.copy(alpha = GLASS_SELECTED_ALPHA).compositeOver(backing),
            selectedLabelColor = Color.White,
        )
    val label = MaterialTheme.typography.labelLarge.copy(shadow = Shadow(Color.Black.copy(alpha = SHADOW_ALPHA), Offset(0f, 1f), 3f))

    @Composable
    fun border(selected: Boolean) = FilterChipDefaults.filterChipBorder(
        enabled = true,
        selected = selected,
        borderColor = Color.White.copy(alpha = GLASS_BORDER_ALPHA),
        selectedBorderColor = colors.primary.copy(alpha = GLASS_SELECTED_BORDER_ALPHA),
        selectedBorderWidth = 1.dp,
    )
    val reorder = remember(state) { ChipReorder(state) }
    Row(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        state.usedTags.forEach { tag ->
            key(tag) {
                val dragging = reorder.dragging == tag
                HoverTooltip(
                    tooltip = {
                        if (reorder.dragging ==
                            null
                        ) {
                            Tooltip("Click to show or hide ${tag.name}; drag to change the order layers stack in")
                        }
                    },
                    Modifier
                        .onPlaced { reorder.place(tag, it.positionInParent().x, it.size.width.toFloat()) }
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer { translationX = reorder.offset(tag) }
                        .pointerInput(tag) {
                            detectHorizontalDragGestures(
                                onDragStart = { reorder.start(tag) },
                                onDragEnd = reorder::end,
                                onDragCancel = reorder::end,
                                onHorizontalDrag = { change, amount ->
                                    change.consume()
                                    reorder.drag(amount)
                                },
                            )
                        },
                ) {
                    FilterChip(
                        selected = shown(tag),
                        onClick = { onToggle(tag) },
                        label = { Text(tag.name, style = label) },
                        leadingIcon = { TagDot(tag) },
                        colors = chipColors,
                        border = border(shown(tag)),
                        elevation = FilterChipDefaults.filterChipElevation(elevation = if (dragging) 6.dp else 0.dp),
                        modifier = Modifier.testTag("layer-chip-${tag.name}"),
                    )
                }
            }
        }
        if (pages > 1) {
            Spacer(Modifier.width(8.dp))
            repeat(pages) { p ->
                FilterChip(
                    selected = page == p,
                    onClick = { onPage(p) },
                    label = { Text("Page ${p + 1}", style = label) },
                    colors = chipColors,
                    border = border(page == p),
                )
            }
        }
    }
}

/**
 * A layer chip being dragged along the bar. It swaps places with a neighbour as soon as its middle passes into it,
 * restacking every card to match, so the bar is always in the order it'll be dropped in; one drag is one step for undo.
 */
private class ChipReorder(private val state: AppState) {
    var dragging by mutableStateOf<LayerTag?>(null)
        private set
    private val bounds = mutableStateMapOf<LayerTag, ClosedFloatingPointRange<Float>>()
    private var startLeft = 0f
    private var delta by mutableFloatStateOf(0f)

    // The dragged chip's left just before a swap: until the bar has been laid out again, it doesn't swap again.
    private var settlingFrom: Float? = null

    fun place(tag: LayerTag, left: Float, width: Float) {
        bounds[tag] = left..(left + width)
    }

    /** How far [tag]'s chip is drawn from where the bar placed it. */
    fun offset(tag: LayerTag): Float = if (dragging == tag) startLeft + delta - (bounds[tag]?.start ?: startLeft) else 0f

    fun start(tag: LayerTag) {
        state.beginStep("Reorder tags")
        dragging = tag
        startLeft = bounds[tag]?.start ?: 0f
        delta = 0f
        settlingFrom = null
    }

    fun drag(dx: Float) {
        delta += dx
        val tag = dragging
        val own = tag?.let { bounds[it] }
        if (tag == null || own == null || settlingFrom == own.start) return
        settlingFrom = null
        val middle = startLeft + delta + (own.endInclusive - own.start) / 2
        val used = state.usedTags
        val target = bounds.entries.firstOrNull { it.key != tag && it.key in used && middle in it.value }?.key ?: return
        settlingFrom = own.start
        state.moveTag(tag, target)
    }

    fun end() {
        if (dragging == null) return
        dragging = null
        delta = 0f
        state.endStep()
    }
}

private const val GLASS_ALPHA = 0.5f
private const val GLASS_DIM_TEXT_ALPHA = 0.75f
private const val GLASS_SELECTED_ALPHA = 0.35f
private const val GLASS_BORDER_ALPHA = 0.3f
private const val GLASS_SELECTED_BORDER_ALPHA = 0.75f
private const val SHADOW_ALPHA = 0.7f

private const val HALO_ALPHA = 0.5f

private const val DRAGGED_FROM_ALPHA = 0.3f
private const val DRAGGED_ALPHA = 0.85f

private val Placement.offset: Offset get() = Offset(xPx.toFloat(), yPx.toFloat())

/** The slot [placement] gives a card, in sheet pixels. */
private fun Layout.slotRect(placement: Placement) = Rect(placement.offset, Size(slot.widthPx.toFloat(), slot.heightPx.toFloat()))

/** Where [card] itself sits in its slot, in sheet pixels: at the size it prints, centred. */
private fun Layout.cardRect(placement: Placement, card: Card): Rect {
    val own = card.size ?: slot
    return Rect(
        Offset(imageX(placement, own.widthPx).toFloat(), imageY(placement, own.heightPx).toFloat()),
        Size(own.widthPx.toFloat(), own.heightPx.toFloat()),
    )
}

/**
 * Marks a selected card at [bounds] (sheet pixels): a light tint over it and a two-tone outline just outside it, dark
 * around light, so it shows on white paper and on dark art alike.
 */
private fun DrawScope.drawSelection(bounds: Rect, view: SheetView, accent: Color, shade: Color) {
    val topLeft = view.toScreen(bounds.topLeft)
    val size = bounds.size * view.scale
    drawRect(accent.copy(alpha = SELECTION_TINT), topLeft, size)
    val outer = 3.dp.toPx()
    val inner = 2.dp.toPx()
    val gap = Offset(outer, outer)
    drawRect(shade, topLeft - gap, Size(size.width + 2 * outer, size.height + 2 * outer), style = Stroke(outer))
    val innerGap = Offset(inner / 2, inner / 2)
    drawRect(accent, topLeft - innerGap, Size(size.width + inner, size.height + inner), style = Stroke(inner))
}

private const val SELECTION_TINT = 0.18f

// The share of the view's height that Page Up and Page Down move the sheet, keeping the rest in view for context.
private const val PAGE_SHARE = 0.9f

/** Moves [view] smoothly [amount] screen pixels down the sheet (up when negative), as Page Down and Page Up do. */
private suspend fun glide(view: SheetView, amount: Float) {
    var done = 0f
    animate(0f, amount) { value, _ ->
        view.pan(Offset(0f, done - value))
        done = value
    }
}

/**
 * How far [glide] has to go to bring the page's top edge (or, with [bottom], its bottom edge) to the edge of the view,
 * clear of the controls floating there: Home and End. None when the page's whole height is already in view.
 */
private fun SheetView.distanceToEdge(bottom: Boolean): Float {
    val height = page.height * scale
    val top = marginPx + topReservePx
    val room = size.height - top - marginPx - bottomReservePx
    if (height <= room) return 0f
    return if (bottom) origin.y - (top + room - height) else origin.y - top
}

/** Draws the paper and every card on the picture's page, with the page's top-left at [origin]. */
private fun DrawScope.drawSheet(picture: SheetPicture, origin: Offset, scale: Float, faded: Int? = null) {
    drawRect(picture.paper, origin, picture.pageSize * scale)
    val layout = picture.layout ?: return
    val view = Rect(Offset.Zero, size)
    picture.areas.forEach { area ->
        val bleed = area.bleed
        val bounds = Rect(
            origin + Offset((area.left - bleed.left).toFloat(), (area.top - bleed.top).toFloat()) * scale,
            origin + Offset((area.right + bleed.right).toFloat(), (area.bottom + bleed.bottom).toFloat()) * scale,
        )
        if (!bounds.overlaps(view)) return@forEach
        val card = picture.cards.getOrNull(area.cardIndex) ?: return@forEach
        val placement = layout.placements.first { it.cardIndex == area.cardIndex }
        val slotTopLeft = origin + placement.offset * scale
        val alpha = if (area.cardIndex == faded) DRAGGED_FROM_ALPHA else 1f
        val sheetCard = card.sheetCard ?: return@forEach
        // Processed layers are drawn as the export renders them, bleed and all, from the bleed's top left.
        val processed = Processed(bounds.topLeft) { layer, processing ->
            ProcessedPreviews.get(layout, area, layer.image.image, sheetCard, processing, picture.fill)
        }
        drawCard(
            card,
            layout,
            placement,
            slotTopLeft,
            scale,
            picture.shown,
            alpha,
            // With fill on, corners are squared off even where the fill reaches no further than the card.
            fillTo = bounds.takeIf { picture.fill != null },
            processing = picture::processing,
            processed = processed,
        )
    }
}

/** Where a card's processed layers are drawn from on screen, and how to get each one (null until it's ready). */
private class Processed(val topLeft: Offset, val image: (CardLayer, Processing) -> BufferedImage?)

/**
 * Draws [card]'s shown layers centred on [placement]'s grid point, with the placement's slot at [topLeft] on screen,
 * each scaled to the card's printed size, bottom first.
 * With [fillTo] (screen pixels), each layer's edges are stretched out to it, as the export does. A layer with
 * [processing] is drawn [processed] once that's ready, and until then (or without it) with just its opacity and depth.
 */
@Suppress("LongParameterList") // Where and how one card is drawn; grouping them would only move the list.
private fun DrawScope.drawCard(
    card: Card,
    layout: Layout,
    placement: Placement,
    topLeft: Offset,
    scale: Float,
    shown: (LayerTag) -> Boolean,
    alpha: Float,
    fillTo: Rect? = null,
    processing: (CardLayer) -> Processing,
    processed: Processed? = null,
) {
    val sheetCard = card.sheetCard ?: return
    card.layers.filter { shown(it.tag) }.forEach { layer ->
        val processing = processing(layer)
        if (!processing.isNone && processed != null) {
            processed.image(layer, processing)?.let { image ->
                drawPreview(image, processed.topLeft, Size(image.width * scale, image.height * scale), alpha)
                return@forEach
            }
        }
        val size = sheetCard.scaled(layer.size)
        val inset =
            Offset(
                (layout.imageX(placement, size.widthPx) - placement.xPx).toFloat(),
                (layout.imageY(placement, size.heightPx) - placement.yPx).toFloat(),
            )
        val at = topLeft + inset * scale
        val drawn = Size(size.widthPx * scale, size.heightPx * scale)
        val layerAlpha = alpha * processing.opacity.toFloat()
        val tone = processing.brightness.takeIf { it < 1.0 }?.let { brightness(it.toFloat()) }
        if (fillTo == null) {
            drawPreview(layer.image.image, at, drawn, layerAlpha, colorFilter = tone)
        } else {
            drawPreviewFilled(layer.image.image, Rect(at, drawn), fillTo, layerAlpha, tone)
        }
    }
}

/** Scales colour by [factor], leaving alpha, as a depth map lower than the tallest is darkened. */
private fun brightness(factor: Float) = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            factor, 0f, 0f, 0f, 0f,
            0f, factor, 0f, 0f, 0f,
            0f, 0f, factor, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/** A message over the sheet, on its own surface so it reads on any paper colour. */
@Composable
private fun Notice(text: String, error: Boolean = false) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant, shadowElevation = 6.dp) {
            Row(
                Modifier.widthIn(max = 420.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (error) {
                    Icon(
                        Icons.Outlined.ErrorOutline,
                        null,
                        Modifier.padding(end = 10.dp).size(20.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = if (error) TextAlign.Start else TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ZoomBar(
    view: SheetView,
    keyLabel: (KeyDeclaration) -> String?,
    paper: Paper,
    dimmed: Boolean,
    onPaper: (Paper) -> Unit,
    modifier: Modifier = Modifier,
) {
    // "Zoom in (Ctrl+=)", or just "Zoom in" once its keys are taken away.
    fun tip(text: String, command: KeyDeclaration, also: String? = null) =
        listOfNotNull(keyLabel(command), also).joinToString(" or ").let { if (it.isEmpty()) text else "$text ($it)" }
    OverlaySurface(modifier) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Hover(tip("Zoom out", SheetKeys.zoomOut, also = "scroll")) {
                IconButton(onClick = view::zoomOut) { Icon(Icons.Outlined.ZoomOut, "Zoom out") }
            }
            Hover("100% is one image pixel per screen pixel") {
                Text(
                    "${(view.scale * PERCENT).roundToInt()}%",
                    Modifier.widthIn(min = 44.dp),
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                )
            }
            Hover(tip("Zoom in", SheetKeys.zoomIn, also = "scroll")) {
                IconButton(onClick = view::zoomIn) { Icon(Icons.Outlined.ZoomIn, "Zoom in") }
            }
            Hover(tip("Fit the page to the view", SheetKeys.fit)) {
                TextButton(onClick = view::fit) { Text("Fit", maxLines = 1, softWrap = false) }
            }
            Hover(tip("One image pixel per screen pixel", SheetKeys.actualSize)) {
                TextButton(onClick = view::native) { Text("1:1", maxLines = 1, softWrap = false) }
            }
            val paperTip =
                when {
                    dimmed -> "${paper.label}, dimmed while White is the only layer shown. Click to change"
                    else -> "${paper.label}, click to change"
                }
            Hover(paperTip) {
                IconButton(onClick = { onPaper(Paper.entries[(paper.ordinal + 1) % Paper.entries.size]) }) {
                    Icon(Icons.Outlined.Contrast, paper.label)
                }
            }
            val measure = view.measure
            val measureTip = if (measure.active) "Stop measuring" else "Measure: drag across the sheet; ends snap to corners and edges"
            Hover(tip(measureTip, SheetKeys.measure)) {
                IconButton(onClick = measure::toggle, modifier = Modifier.testTag("measure")) {
                    Icon(
                        Icons.Outlined.Straighten,
                        "Measure",
                        tint = if (measure.active) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                    )
                }
            }
        }
    }
}

private const val PERCENT = 100

/** How opaque the controls floating over the sheet are: enough to read, light enough to see the sheet through. */
const val OVERLAY_ALPHA = 0.8f

/** The translucent panel the controls floating over the sheet sit on. */
@Composable
fun OverlaySurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = OVERLAY_ALPHA),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        content = content,
    )
}

@Composable
private fun Hover(text: String, content: @Composable () -> Unit) {
    HoverTooltip(tooltip = { Tooltip(text) }) { content() }
}
