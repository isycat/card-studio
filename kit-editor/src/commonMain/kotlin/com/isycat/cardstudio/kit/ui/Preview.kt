package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.boundingRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.generator.GeneratorMenuItem
import com.isycat.cardstudio.kit.platform.ReceivePageTransfers
import com.isycat.cardstudio.kit.platform.Received
import com.isycat.cardstudio.kit.platform.receiveDrop
import com.isycat.compose.components.ClassicButtonDefaults

/**
 * The card on the preview at [view]'s zoom: its shadow, the see-through checkerboard under it (or [under], when one
 * layer is shown), and the card itself, which [draw] draws in card pixels ([cardSize]). Its corners are rounded by
 * [cornerShare] of its width.
 */
fun DrawScope.drawPreviewCard(cardSize: Size, view: PreviewView, cornerShare: Float, under: Color?, draw: DrawScope.() -> Unit) {
    val shape = view.cardShape(cardSize, cornerShare)
    val bounds = shape.boundingRect
    val corner = shape.topLeftCornerRadius
    translate(0f, SHADOW_DROP) { drawRoundRect(Color.Black.copy(alpha = SHADOW_ALPHA), bounds.topLeft, bounds.size, corner) }
    if (under != null) drawRoundRect(under, bounds.topLeft, bounds.size, corner) else drawSeeThrough(bounds, corner)
    withTransform({
        translate(view.origin.x, view.origin.y)
        scale(view.scale, view.scale, Offset.Zero)
    }) {
        draw()
    }
}

/**
 * The card's shape on the preview at [view]'s zoom: its box on screen, its corners rounded by [cornerShare] of its width
 * ([cardSize] is in card pixels). It's where [drawPreviewCard] draws the card, and what keeps outlines on it.
 */
fun PreviewView.cardShape(cardSize: Size, cornerShare: Float): RoundRect {
    val bounds = toScreen(Rect(Offset.Zero, cardSize))
    return RoundRect(bounds, CornerRadius(bounds.width * cornerShare))
}

/**
 * The outline round a part of the card on the preview, just outside [rect]: solid for the picked one, [dashed] for the
 * one pointed at. It's drawn in [color] over a thin dark edge, so it shows on a light frame (a silver strip, a pale
 * name bar) as well as on a dark one. Given the [card]'s shape ([cardShape]), it stays on the card: a part that reaches
 * the card's edge is outlined just inside it instead, its corners rounded as the card's are where it meets them, and
 * nothing of it is drawn past the card.
 */
fun DrawScope.drawPartOutline(rect: Rect, color: Color, dashed: Boolean, card: RoundRect? = null) {
    val width = if (dashed) HOVER_STROKE else PICKED_STROKE
    val line = Stroke(width, pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(DASH, DASH)) else null)
    val edge = Stroke(width + 2 * OUTLINE_EDGE)
    val around = rect.inflate(OUTLINE_PAD)
    val shape =
        if (card == null) {
            RoundRect(around, CornerRadius(OUTLINE_CORNER))
        } else {
            val inside = card.boundingRect.deflate(edge.width / 2)
            val box = around.intersect(inside)
            if (box.width <= 0f || box.height <= 0f) return
            onCard(box, inside, card, edge.width / 2)
        }
    val outline = Path().apply { addRoundRect(shape) }
    val draw: DrawScope.() -> Unit = {
        drawPath(outline, OUTLINE_UNDER, style = edge)
        drawPath(outline, color, style = line)
    }
    if (card == null) draw() else clipPath(Path().apply { addRoundRect(card) }, block = draw)
}

// [box] (kept [inside] the card) with the outline's own corners, except where it meets the card's edges at one of the
// card's corners: there it rounds as the card does, [inset] in from it, so it runs along the card's edge.
private fun onCard(box: Rect, inside: Rect, card: RoundRect, inset: Float): RoundRect {
    val left = box.left <= inside.left
    val top = box.top <= inside.top
    val right = box.right >= inside.right
    val bottom = box.bottom >= inside.bottom
    fun corner(meets: Boolean, of: CornerRadius) =
        if (meets) CornerRadius(maxOf(OUTLINE_CORNER, of.x - inset), maxOf(OUTLINE_CORNER, of.y - inset)) else CornerRadius(OUTLINE_CORNER)
    return RoundRect(
        box,
        topLeft = corner(left && top, card.topLeftCornerRadius),
        topRight = corner(right && top, card.topRightCornerRadius),
        bottomRight = corner(right && bottom, card.bottomRightCornerRadius),
        bottomLeft = corner(left && bottom, card.bottomLeftCornerRadius),
    )
}

/** A checkerboard in the card's shape, the usual sign of see-through, under wherever the card draws nothing. */
private fun DrawScope.drawSeeThrough(bounds: Rect, corner: CornerRadius) {
    drawRoundRect(SEE_THROUGH_LIGHT, bounds.topLeft, bounds.size, corner)
    val clip = Path().apply { addRoundRect(RoundRect(bounds, corner)) }
    clipPath(clip) {
        val cell = SEE_THROUGH_CELL.toPx()
        var y = bounds.top
        var row = 0
        while (y < bounds.bottom) {
            var x = bounds.left + (row % 2) * cell
            while (x < bounds.right) {
                drawRect(SEE_THROUGH_DARK, Offset(x, y), Size(cell, cell))
                x += 2 * cell
            }
            y += cell
            row++
        }
    }
}

/** One of the chips over the preview's top-left corner that pick which layer it shows, like cardSTUDIO's layer bar. */
@Composable
fun LayerChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = OVERLAY_ALPHA),
        ),
        border = ClassicButtonDefaults.filterChipBorder(enabled = true, selected = selected),
    )
}

/**
 * The card's file menu over the preview's top-right corner: its [title], with a dot while it's [dirty], opening the
 * file commands ([items]: new, open, save, close, export). While something runs ([busy]), it says what instead.
 */
@Composable
fun CardFileMenu(title: String, dirty: Boolean, busy: String?, items: List<GeneratorMenuItem>, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OverlaySurface(
            Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable(enabled = busy == null) { open = true }
                .pointerHoverIcon(if (busy == null) PointerIcon.Hand else PointerIcon.Default),
        ) {
            Row(
                Modifier.padding(start = 12.dp, end = 6.dp).widthIn(max = 300.dp).padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (busy != null) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Text(busy, Modifier.padding(end = 6.dp), style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
                } else {
                    Text(
                        title,
                        Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (dirty) {
                        Hover("Unsaved changes") { Box(Modifier.size(8.dp).background(colors.primary, CircleShape)) }
                    }
                    Icon(Icons.Default.ArrowDropDown, "File", Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                }
            }
        }
        PopupMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { item ->
                MenuEntry(item.label, { open = false }, item.icon, item.shortcut, item.enabled, item.onClick)
            }
        }
    }
}

/** The preview's zoom controls: out, the zoom as a percentage of the exported size, in, and fit. */
@Composable
fun ZoomBar(view: PreviewView, modifier: Modifier = Modifier) {
    OverlaySurface(modifier) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Hover("Zoom out (Ctrl+minus or scroll)") { IconButton(onClick = view::zoomOut) { Icon(Icons.Outlined.ZoomOut, "Zoom out") } }
            Hover("100% is one exported pixel per screen pixel") {
                Text(
                    "${view.percent}%",
                    Modifier.widthIn(min = 44.dp),
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                )
            }
            Hover("Zoom in (Ctrl+plus or scroll)") { IconButton(onClick = view::zoomIn) { Icon(Icons.Outlined.ZoomIn, "Zoom in") } }
            Hover("Fit the card to the view (Ctrl+0)") { TextButton(onClick = view::fit) { Text("Fit", maxLines = 1, softWrap = false) } }
        }
    }
}

/**
 * The translucent panel the controls floating over the preview sit on, as cardSTUDIO's. [solid] takes the card out from
 * behind it instead, and lifts it off the preview, for the panels that are read and typed into rather than glanced at.
 */
@Composable
fun OverlaySurface(modifier: Modifier = Modifier, solid: Boolean = false, content: @Composable () -> Unit) {
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    Surface(
        modifier,
        shape = MaterialTheme.shapes.small,
        color = if (solid) surface else surface.copy(alpha = OVERLAY_ALPHA),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = if (solid) OVERLAY_LIFT else 0.dp,
        content = content,
    )
}

/**
 * Accepts files or image data dragged in from outside the app, outlined while one hovers, as cardSTUDIO's sheet does,
 * handing [onDrop] a way to read them. In the browser it takes files dropped anywhere on the page while it's on screen,
 * and what's pasted in the page, which goes to [onPaste] (the desktop reads the clipboard when the paste key asks).
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun Modifier.fileDropTarget(onDrop: (read: () -> Received?) -> Unit, onPaste: (read: () -> Received?) -> Unit = onDrop): Modifier {
    var hovering by remember { mutableStateOf(false) }
    val drop by rememberUpdatedState(onDrop)
    ReceivePageTransfers(drop = { drop(it) }, paste = onPaste, hovering = { hovering = it })
    val target =
        remember {
            object : DragAndDropTarget {
                override fun onEntered(event: DragAndDropEvent) {
                    hovering = true
                }

                override fun onExited(event: DragAndDropEvent) {
                    hovering = false
                }

                override fun onEnded(event: DragAndDropEvent) {
                    hovering = false
                }

                override fun onDrop(event: DragAndDropEvent): Boolean {
                    hovering = false
                    receiveDrop(event, drop)
                    return true
                }
            }
        }
    val highlight = if (hovering) Modifier.border(2.dp, MaterialTheme.colorScheme.primary) else Modifier
    return this.dragAndDropTarget(shouldStartDragAndDrop = { true }, target = target).then(highlight)
}

/** How opaque the panels floating over the preview are. */
const val OVERLAY_ALPHA = 0.8f

private val OVERLAY_LIFT = 8.dp

private val SEE_THROUGH_LIGHT = Color(0xFF3A3A40)
private val SEE_THROUGH_DARK = Color(0xFF2E2E33)
private val SEE_THROUGH_CELL = 8.dp
private const val SHADOW_DROP = 6f
private const val SHADOW_ALPHA = 0.25f
private const val OUTLINE_PAD = 4f
private const val HOVER_STROKE = 1.5f
private const val PICKED_STROKE = 2.5f
private const val OUTLINE_CORNER = 6f
private const val DASH = 6f

// The dark edge on either side of an outline, so it shows on light parts of the card.
private const val OUTLINE_EDGE = 1f
private val OUTLINE_UNDER = Color.Black.copy(alpha = 0.55f)
