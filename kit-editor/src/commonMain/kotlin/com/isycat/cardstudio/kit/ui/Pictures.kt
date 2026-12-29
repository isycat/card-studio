package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.editor.CardActions
import com.isycat.cardstudio.kit.editor.PictureStore
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Icon
import com.isycat.compose.ditto.MenuEntry
import com.isycat.compose.ditto.MenuItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import toolkit.files.FilePath
import kotlin.coroutines.CoroutineContext
import kotlin.math.roundToInt
import org.jetbrains.skia.Image as SkiaImage

/**
 * The menu entries for a picture's [file] (null when it isn't one): reading it again ([canReload]), choosing another, and,
 * where the program can, showing it in its directory and copying its path with [actions].
 */
fun pictureFileMenu(
    actions: CardActions<*>,
    file: FilePath?,
    canReload: Boolean,
    onReload: () -> Unit,
    onReplace: () -> Unit,
): List<MenuEntry> = listOfNotNull(
    MenuItem("Reload picture", DittoIcons.Refresh, enabled = canReload, onClick = onReload),
    MenuItem("Replace picture…", KitIcons.FindPicture, onClick = onReplace),
    actions.reveal?.let { reveal -> MenuItem("Show in directory", DittoIcons.FolderOpen, enabled = file != null) { file?.let(reveal) } },
    actions.reveal?.let { MenuItem("Copy path", DittoIcons.ContentCopy, enabled = file != null) { file?.let(actions::copyPath) } },
)

/** A picture's name for lists: its file's name (`C:\art\mewtwo.png` as `mewtwo.png`), or the web address's last part. */
fun pictureFileName(source: String): String =
    source.substringAfterLast('/').substringAfterLast('\\').substringBefore('?').ifBlank { source }

/**
 * A small square of [source] from [store], cropped to fill it, or a picture icon while it loads (or if it can't be
 * read). It's read on [reading], the thread the store's pictures are drawn on.
 */
@Composable
fun PictureThumbnail(store: PictureStore<*>, source: String, size: Dp, reading: CoroutineContext) {
    val image by produceState<ImageBitmap?>(null, source, store.version) {
        value = withContext(reading) { runCatching { store.picture(source)?.let(::thumbnail) }.getOrNull() }
    }
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier.size(size).clip(shape).background(Ditto.colors.well).border(1.dp, Ditto.colors.outlineVariant, shape),
        contentAlignment = Alignment.Center,
    ) {
        val shown = image
        if (shown != null) {
            Image(shown, null, Modifier.size(size), contentScale = ContentScale.Crop)
        } else {
            Icon(DittoIcons.Image, null, size = size / 2)
        }
    }
}

/**
 * Small pictures from a store for a shared list that draws its rows, as suggestions are: each source's painter draws nothing
 * until its picture is read, and then the picture, cropped to fill its place.
 */
class PicturePainters internal constructor(
    private val store: PictureStore<*>,
    private val reading: CoroutineContext,
    private val scope: CoroutineScope,
) {
    private val made = HashMap<String, Painter>()

    fun of(source: String): Painter = made.getOrPut(source) {
        val painter = StoredPicture()
        scope.launch {
            // A picture that has to be fetched first is tried again as the store gets more.
            painter.image = snapshotFlow { store.version }.mapNotNull {
                withContext(reading) { runCatching { store.picture(source)?.let(::thumbnail) }.getOrNull() }
            }.first()
        }
        painter
    }
}

/** [PicturePainters] of [store], read on [reading], the thread the store's pictures are drawn on. */
@Composable
fun rememberPicturePainters(store: PictureStore<*>, reading: CoroutineContext): PicturePainters {
    val scope = rememberCoroutineScope()
    return remember(store, reading) { PicturePainters(store, reading, scope) }
}

private class StoredPicture : Painter() {
    var image by mutableStateOf<ImageBitmap?>(null)

    override val intrinsicSize get() = Size.Unspecified

    override fun DrawScope.onDraw() {
        val image = image ?: return
        val side = minOf(image.width, image.height)
        drawImage(
            image,
            IntOffset((image.width - side) / 2, (image.height - side) / 2),
            IntSize(side, side),
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = FilterQuality.High,
        )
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
 * A picture's size, rotation, opacity, place on the card (as a share of it) and mirroring. Each change names the property
 * it changes, so a run of changes to one (a drag) can be one step to undo.
 */
@Composable
internal fun PicturePlaceSettings(place: PicturePlace, change: (property: String, (PicturePlace) -> PicturePlace) -> Unit) {
    fun scale(v: Double) = change("scale") { it.copy(scale = v) }

    fun rotation(v: Double) = change("rotation") { it.copy(rotation = v) }

    fun opacity(v: Double) = change("opacity") { it.copy(opacity = v) }
    SettingRow("Size", menu = backTo("100%") { scale(1.0) }) { SliderField(place.scale, ::scale, SCALES, unit = "%", shownScale = PERCENT) }
    PlaceRow("Across", place.x, Ditto.colors.axisX) { v -> change("x") { it.copy(x = v) } }
    PlaceRow("Down", place.y, Ditto.colors.axisY) { v -> change("y") { it.copy(y = v) } }
    SettingRow("Rotation", menu = backTo("0°") { rotation(0.0) }) { SliderField(place.rotation, ::rotation, TURNS, unit = "°") }
    SettingRow(
        "Opacity",
        menu = backTo("100%") {
            opacity(1.0)
        },
    ) { SliderField(place.opacity, ::opacity, 0.0..1.0, unit = "%", shownScale = PERCENT) }
    SwitchRow("Mirror", place.mirrored, { v -> change("mirrored") { it.copy(mirrored = v) } })
}

/** How far something is moved across or down the card, as a share of it, by the [name] of that way. */
@Composable
fun PlaceRow(name: String, value: Double, axis: Color, onChange: (Double) -> Unit) {
    SettingRow(name, menu = backTo("0%") { onChange(0.0) }) {
        NumberField(value * PERCENT, { onChange(it / PERCENT) }, PLACES, Modifier.weight(1f), "%", 1, axis = axis, soft = true)
    }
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

/** A picture's hue, saturation, brightness, contrast, blur and colourize. Each change names the property it changes. */
@Composable
internal fun PictureColourSettings(colour: PictureColour, change: (property: String, (PictureColour) -> PictureColour) -> Unit) {
    fun hue(v: Double) = change("hue") { it.copy(hue = v) }

    fun saturation(v: Double) = change("saturation") { it.copy(saturation = v) }

    fun brightness(v: Double) = change("brightness") { it.copy(brightness = v) }

    fun contrast(v: Double) = change("contrast") { it.copy(contrast = v) }

    fun blur(v: Double) = change("blur") { it.copy(blur = v) }
    SettingRow("Hue", menu = backTo("0°") { hue(0.0) }) { SliderField(colour.hue, ::hue, TURNS, unit = "°") }
    listOf(
        Triple("Saturation", colour.saturation, ::saturation),
        Triple("Brightness", colour.brightness, ::brightness),
        Triple("Contrast", colour.contrast, ::contrast),
    ).forEach { (label, value, set) ->
        SettingRow(label, menu = backTo("100%") { set(1.0) }) { SliderField(value, set, 0.0..2.0, unit = "%", shownScale = PERCENT) }
    }
    SettingRow("Blur", menu = backTo("0 px") { blur(0.0) }) { SliderField(colour.blur, ::blur, 0.0..MOST_BLUR, unit = "px") }
    SwitchRow("Colourize", colour.colorize, { v ->
        change("colorize") { it.copy(colorize = v) }
    }, hint = "One hue, keeping its light and dark")
}

private const val THUMB_PX = 96
private const val PERCENT = 100.0
private const val MOST_BLUR = 40.0
private val SCALES = 0.1..4.0
private val TURNS = -180.0..180.0

// Dragging goes as far as the card is wide or high; a picture larger than the card can be typed further.
private val PLACES = -100.0..100.0
