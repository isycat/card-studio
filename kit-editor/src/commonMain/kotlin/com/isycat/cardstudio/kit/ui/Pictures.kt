package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.editor.PictureStore
import com.isycat.cardstudio.kit.io.LocalFile
import com.isycat.cardstudio.kit.io.isFile
import com.isycat.cardstudio.kit.io.path
import com.isycat.cardstudio.kit.platform.canShowFiles
import com.isycat.compose.components.ClassicButtonDefaults
import kotlinx.coroutines.withContext
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import kotlin.coroutines.CoroutineContext
import kotlin.math.roundToInt
import org.jetbrains.skia.Image as SkiaImage

/** A button under a list that adds to it ("Add picture…"), with its [icon]. */
@Composable
fun AddButton(label: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = ControlShape,
        colors = ClassicButtonDefaults.outlinedButtonColors(),
        border = ClassicButtonDefaults.outlinedButtonBorder(),
        contentPadding = PaddingValues(horizontal = 10.dp),
        modifier = modifier.height(ControlHeight),
    ) {
        Icon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * One picture in a list of them: its thumbnail, [name] and [detail] (or that its file is missing), and a handle to drag
 * it to another place in the stack ([place] of [count] in [reorder]). Hovered or [selected], it shows the game's
 * [buttons], Remove, and a More menu of [menu] (also on right-click), which is given the picture's file.
 *
 * [modifier] goes on the row before its clip (where a game marks the row as the picture's part of the card), and
 * [reading] is where the thumbnail is read from [store].
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PictureRow(
    store: PictureStore<*>,
    source: String,
    name: String,
    detail: String,
    selected: Boolean,
    reorder: ReorderState,
    place: Int,
    count: Int,
    reading: CoroutineContext,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    buttons: @Composable RowScope.() -> Unit = {},
    shownButtons: @Composable RowScope.() -> Unit = {},
    dimmed: Boolean = false,
    menu: @Composable ColumnScope.(file: LocalFile?, close: () -> Unit) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var menuOpen by remember { mutableStateOf(false) }
    val file = remember(source, store.version) { store.fileOf(source) }
    val missing = remember(file, store.version) { file != null && !file.isFile }
    val dragged = reorder.dragging == place
    Row(
        Modifier
            .fillMaxWidth()
            .height(PICTURE_ROW_HEIGHT)
            .reorderRow(reorder, place, count, MaterialTheme.shapes.small)
            .then(modifier)
            .clip(MaterialTheme.shapes.small)
            .background(
                when {
                    selected -> colors.secondaryContainer
                    dragged -> colors.surfaceContainerHigh
                    else -> Color.Transparent
                },
            ).hoverable(interaction)
            .reorderDrag(reorder, place)
            .clickable(onClick = onClick)
            .onPointerEvent(PointerEventType.Press) { if (it.buttons.isSecondaryPressed) menuOpen = true }
            .padding(start = 2.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DragHandle(reorder, place, Modifier.alpha(if (hovered || selected || dragged) 1f else HANDLE_RESTING_ALPHA))
        Spacer(Modifier.width(6.dp))
        Box(Modifier.alpha(if (dimmed) DIMMED_ALPHA else 1f)) { PictureThumbnail(store, source, THUMB_SIZE, reading) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).alpha(if (dimmed) DIMMED_ALPHA else 1f)) {
            Hover(file?.path ?: name) {
                Text(
                    name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) colors.onSecondaryContainer else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                if (missing) "File not found" else detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (missing) colors.error else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (listOf(hovered, selected, menuOpen, dragged).any { it }) {
            Row(Modifier.padding(start = 6.dp)) {
                buttons()
                SmallIconButton("Remove", Icons.Outlined.Delete, onClick = onRemove)
                Box {
                    SmallIconButton("More", Icons.Default.MoreVert) { menuOpen = true }
                    PopupMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) { menu(file) { menuOpen = false } }
                }
            }
        }
        // Always shown, at the row's end, so a hidden picture can be found and shown again without hovering.
        shownButtons()
    }
}

/**
 * The menu entries for a picture's [file] (null when it isn't one): reading it again ([canReload]), choosing another,
 * and, where the platform has files ([canShowFiles]; not in the browser), showing it in its folder and copying its
 * path. What the platform can't do isn't offered at all, rather than greyed out.
 */
@Composable
fun PictureFileMenu(
    file: LocalFile?,
    canReload: Boolean,
    close: () -> Unit,
    onReload: () -> Unit,
    onReplace: () -> Unit,
    onReveal: (LocalFile) -> Unit,
    onCopyPath: (LocalFile) -> Unit,
) {
    MenuEntry("Reload picture", close, Icons.Outlined.Refresh, enabled = canReload, action = onReload)
    MenuEntry("Replace picture…", close, Icons.Outlined.ImageSearch, action = onReplace)
    if (!canShowFiles) return
    MenuEntry("Show in folder", close, Icons.Outlined.FolderOpen, enabled = file?.isFile == true) { file?.let(onReveal) }
    MenuEntry("Copy path", close, Icons.Outlined.ContentCopy, enabled = file != null) { file?.let(onCopyPath) }
}

/** A picture's name for lists: its file's name (`C:\art\mewtwo.png` as `mewtwo.png`), or the web address's last part. */
fun pictureFileName(source: String): String =
    source.substringAfterLast('/').substringAfterLast('\\').substringBefore('?').ifBlank { source }

/**
 * A small square of [source] from [store], cropped to fill it, or a picture icon while it loads (or if it can't be
 * read). It's read on [reading], the thread the store's pictures are drawn on.
 */
@Composable
fun PictureThumbnail(store: PictureStore<*>, source: String, size: Dp, reading: CoroutineContext) {
    val colors = MaterialTheme.colorScheme
    val image by produceState<ImageBitmap?>(null, source, store.version) {
        value = withContext(reading) { runCatching { store.picture(source)?.let(::thumbnail) }.getOrNull() }
    }
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier.size(size).clip(shape).background(colors.surfaceVariant).border(1.dp, colors.outlineVariant, shape),
        contentAlignment = Alignment.Center,
    ) {
        val shown = image
        if (shown != null) {
            Image(shown, null, Modifier.size(size), contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Outlined.Image, null, Modifier.size(size / 2), tint = colors.onSurfaceVariant)
        }
    }
}

/** [image] scaled down to [THUMB_PX] on its longer side, smoothly. */
private fun thumbnail(image: SkiaImage): ImageBitmap {
    val scale = THUMB_PX.toFloat() / maxOf(image.width, image.height)
    val w = (image.width * scale).roundToInt().coerceAtLeast(1)
    val h = (image.height * scale).roundToInt().coerceAtLeast(1)
    val surface = Surface.makeRasterN32Premul(w, h)
    surface.canvas.drawImageRect(
        image,
        Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
        Rect.makeWH(w.toFloat(), h.toFloat()),
        FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
        null,
        true,
    )
    return surface.makeImageSnapshot().toComposeImageBitmap()
}

/** Where a picture sits on the card, as [PicturePlaceSettings] edits it. */
data class PicturePlace(val scale: Double, val x: Double, val y: Double, val rotation: Double, val opacity: Double, val mirrored: Boolean)

/**
 * A picture's size, position (as a share of the card), rotation, opacity and mirroring. Each change names the property
 * it changes, so a run of changes to one (a slider's drag) can be one step to undo.
 */
@Composable
fun PicturePlaceSettings(place: PicturePlace, change: (property: String, (PicturePlace) -> PicturePlace) -> Unit) {
    SettingRow("Size") {
        SliderField(place.scale, { v -> change("scale") { it.copy(scale = v) } }, 0.1..4.0, unit = "%", shownScale = PERCENT, default = 1.0)
    }
    SettingRow("Across") {
        NumberField(place.x * PERCENT, { v -> change("x") { it.copy(x = v / PERCENT) } }, Modifier.weight(1f), unit = "%", decimals = 1)
    }
    SettingRow("Down") {
        NumberField(place.y * PERCENT, { v -> change("y") { it.copy(y = v / PERCENT) } }, Modifier.weight(1f), unit = "%", decimals = 1)
    }
    SettingRow("Rotation") {
        SliderField(place.rotation, { v -> change("rotation") { it.copy(rotation = v) } }, -180.0..180.0, unit = "°", default = 0.0)
    }
    SettingRow("Opacity") {
        SliderField(place.opacity, { v ->
            change("opacity") { it.copy(opacity = v) }
        }, 0.0..1.0, unit = "%", shownScale = PERCENT, default = 1.0)
    }
    SwitchRow("Mirror", place.mirrored, { v -> change("mirrored") { it.copy(mirrored = v) } })
}

/** How a picture is coloured, as [PictureColourSettings] edits it; the defaults leave it as it is. */
data class PictureColour(
    val hue: Double = 0.0,
    val saturation: Double = 1.0,
    val brightness: Double = 1.0,
    val contrast: Double = 1.0,
    val blur: Double = 0.0,
    val colorize: Boolean = false,
)

/**
 * The Colour group: its title, with Reset while anything is changed ([colour], or the game's own [extra] settings when
 * [extraChanged]; [onReset] puts both back), then hue, saturation, brightness, contrast, blur, colourize and [extra].
 * Each change names the property it changes, as in [PicturePlaceSettings].
 */
@Composable
fun PictureColourSettings(
    colour: PictureColour,
    change: (property: String, (PictureColour) -> PictureColour) -> Unit,
    onReset: () -> Unit,
    extraChanged: Boolean = false,
    extra: @Composable () -> Unit = {},
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GroupTitle("Colour", Modifier.weight(1f))
        if (colour != PictureColour() || extraChanged) {
            TextButton(onClick = onReset, contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.height(28.dp)) {
                Text("Reset", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    SettingRow("Hue") { SliderField(colour.hue, { v -> change("hue") { it.copy(hue = v) } }, -180.0..180.0, unit = "°", default = 0.0) }
    SettingRow("Saturation") {
        SliderField(colour.saturation, { v ->
            change("saturation") { it.copy(saturation = v) }
        }, 0.0..2.0, unit = "%", shownScale = PERCENT, default = 1.0)
    }
    SettingRow("Brightness") {
        SliderField(colour.brightness, { v ->
            change("brightness") { it.copy(brightness = v) }
        }, 0.0..2.0, unit = "%", shownScale = PERCENT, default = 1.0)
    }
    SettingRow("Contrast") {
        SliderField(colour.contrast, { v ->
            change("contrast") { it.copy(contrast = v) }
        }, 0.0..2.0, unit = "%", shownScale = PERCENT, default = 1.0)
    }
    SettingRow("Blur") { SliderField(colour.blur, { v -> change("blur") { it.copy(blur = v) } }, 0.0..40.0, unit = "px", default = 0.0) }
    SwitchRow("Colourize", colour.colorize, { v ->
        change("colorize") { it.copy(colorize = v) }
    }, hint = "One hue, keeping its light and dark")
    extra()
}

private val PICTURE_ROW_HEIGHT = 44.dp
private const val HANDLE_RESTING_ALPHA = 0.4f

// A hidden picture's thumbnail and name.
private const val DIMMED_ALPHA = 0.4f
private val THUMB_SIZE = 32.dp
private const val THUMB_PX = 96
private const val PERCENT = 100.0
