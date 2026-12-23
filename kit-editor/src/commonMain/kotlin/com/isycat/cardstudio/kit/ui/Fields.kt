package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.platform.plainNumber
import kotlin.math.abs

// The panels' text fields: plain, numeric and colour, all drawn with the same frame.

/**
 * A one-line text field in the panel's style. [trailing] sits inside the field after the text (a unit, a button).
 * Enter calls [onSubmit]; Escape calls [onCancel] and leaves the field.
 */
@Composable
fun PanelField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    isError: Boolean = false,
    onSubmit: () -> Unit = {},
    onCancel: (() -> Unit)? = null,
    onFocusLost: () -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var wasFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        interactionSource = interaction,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        modifier =
        modifier
            .height(ControlHeight)
            .textFieldFocus()
            .onFocusChanged {
                if (wasFocused && !it.isFocused) onFocusLost()
                wasFocused = it.isFocused
            }.onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Enter, Key.NumPadEnter -> {
                        onSubmit()
                        true
                    }

                    Key.Escape -> {
                        onCancel?.invoke()
                        focusManager.clearFocus()
                        true
                    }

                    else -> false
                }
            },
        decorationBox = { field ->
            FieldFrame(focused = focused, isError = isError) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty() && placeholder != null) Placeholder(placeholder)
                    field()
                }
                trailing()
            }
        },
    )
}

/** The outline every field draws: 1dp, 2dp and lavender while focused, red while wrong. */
@Composable
fun FieldFrame(
    focused: Boolean,
    isError: Boolean,
    modifier: Modifier = Modifier,
    multiLine: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val outline =
        when {
            isError -> colors.error
            focused -> colors.primary
            else -> colors.outline
        }
    Row(
        modifier
            .fillMaxWidth()
            .then(if (multiLine) Modifier.heightIn(min = ControlHeight) else Modifier.height(ControlHeight))
            .border(if (focused || isError) 2.dp else 1.dp, outline, ControlShape)
            .padding(start = 12.dp, end = 10.dp, top = if (multiLine) 6.dp else 0.dp, bottom = if (multiLine) 6.dp else 0.dp),
        verticalAlignment = if (multiLine) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

@Composable
fun Placeholder(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Small grey text inside a field, after what's typed: a unit, or how the card prints it. */
@Composable
fun FieldNote(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, maxLines = 1)
}

/**
 * A number typed in a field: shown with [decimals] places and [unit] after it, applied as it's typed when it reads and
 * lies in [range]. The arrow keys step it by [step] (ten steps with Shift). Anything else is put back on leaving.
 */
@Composable
fun NumberField(
    value: Double,
    onChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
    unit: String? = null,
    range: ClosedFloatingPointRange<Double> = -1e6..1e6,
    decimals: Int = 0,
    step: Double = 1.0,
) {
    val shown = value.shown(decimals)
    var text by remember { mutableStateOf(shown) }
    // Outside changes (a drag, an undo) replace the text unless it already says the same thing.
    LaunchedEffect(value) { if (text.toDoubleOrNull()?.let { abs(it - value) < 1e-9 } != true) text = shown }
    val typed = text.trim().replace(',', '.').toDoubleOrNull()
    val valid = typed != null && typed in range
    val current by rememberUpdatedState(value)
    PanelField(
        value = text,
        onValueChange = {
            text = it
            it.trim().replace(',', '.').toDoubleOrNull()?.takeIf { v -> v in range }?.let(onChange)
        },
        modifier =
        modifier.onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val by =
                when (event.key) {
                    Key.DirectionUp -> step
                    Key.DirectionDown -> -step
                    else -> return@onPreviewKeyEvent false
                } * (if (event.isShiftPressed) SHIFT_STEPS else 1.0)
            val next = (current + by).coerceIn(range.start, range.endInclusive)
            text = next.shown(decimals)
            onChange(next)
            true
        },
        isError = !valid,
        onSubmit = { text = shown },
        onCancel = { text = shown },
        onFocusLost = { text = shown },
    ) { unit?.let { FieldNote(it) } }
}

private const val SHIFT_STEPS = 10.0

/** [this] with at most [decimals] places and no needless trailing zeros. */
fun Double.shown(decimals: Int): String = plainNumber(this, decimals).let { if (it == "-0") "0" else it }

/**
 * A colour typed as `#RRGGBB` (or `#RRGGBBAA`), with a swatch of it; empty for [emptyLabel] (the design's own).
 * Applied once it reads as a colour.
 */
@Composable
fun ColorField(value: String?, onChange: (String?) -> Unit, modifier: Modifier = Modifier, emptyLabel: String = "Design's own") {
    var text by remember { mutableStateOf(value.orEmpty()) }
    LaunchedEffect(value) { if (normaliseColor(text) != value) text = value.orEmpty() }
    val parsed = parseColor(text)
    PanelField(
        value = text,
        onValueChange = {
            text = it
            when {
                it.isBlank() -> onChange(null)
                parseColor(it) != null -> onChange(normaliseColor(it))
            }
        },
        modifier = modifier,
        placeholder = emptyLabel,
        isError = text.isNotBlank() && parsed == null,
        onFocusLost = { text = value.orEmpty() },
    ) {
        if (parsed != null) {
            Box(
                Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(parsed)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)),
            )
        }
    }
}

/** `#rgb`, `#rrggbb` or `#rrggbbaa` (the `#` optional) as a colour, or null. */
fun parseColor(text: String): Color? {
    val hex = normaliseColor(text)?.removePrefix("#") ?: return null
    val argb = hex.toLong(HEX)
    return if (hex.length == RGB_DIGITS) {
        Color(OPAQUE or argb)
    } else {
        Color(((argb and ALPHA_MASK) shl ALPHA_SHIFT) or (argb ushr BYTE_BITS))
    }
}

/** [text] as `#RRGGBB` or `#RRGGBBAA` when it's a colour, null otherwise. */
fun normaliseColor(text: String): String? {
    val hex = text.trim().removePrefix("#").uppercase()
    if (hex.isEmpty() || hex.any { it !in "0123456789ABCDEF" }) return null
    return when (hex.length) {
        SHORT_DIGITS -> "#" + hex.map { "$it$it" }.joinToString("")
        RGB_DIGITS, RGBA_DIGITS -> "#$hex"
        else -> null
    }
}

private const val HEX = 16
private const val OPAQUE = 0xFF000000
private const val SHORT_DIGITS = 3
private const val RGB_DIGITS = 6
private const val RGBA_DIGITS = 8
private const val ALPHA_MASK = 0xFFL
private const val ALPHA_SHIFT = 24
private const val BYTE_BITS = 8
