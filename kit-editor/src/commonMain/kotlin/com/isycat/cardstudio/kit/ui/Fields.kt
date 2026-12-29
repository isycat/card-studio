package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.isycat.cardstudio.kit.platform.plainNumber
import com.isycat.compose.ditto.ColourField
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.Field
import com.isycat.compose.ditto.Kind
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.Paint
import com.isycat.compose.ditto.Suggestion
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.Tooltip
import com.isycat.compose.ditto.NumberField as DittoNumberField

// The panels' text fields: plain, numeric and colour.

/** A one-line text field, whose text is kept with each letter typed. [trailing] sits at its end. Enter calls [onSubmit].
 * [suggest] gives what could finish the text, shown under it. */
@Composable
fun PanelField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    onSubmit: (() -> Unit)? = null,
    suggest: ((String) -> List<Suggestion>)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    // A live field shows no suggestions (EDITOR-221): one with them hears each letter as a draft, and Escape puts back what was there.
    val live = suggest == null
    var before by remember { mutableStateOf<String?>(null) }
    Field(
        value,
        {
            before = null
            onValueChange(it)
        },
        LocalControlName.current,
        modifier.textFieldFocus(),
        placeholder.orEmpty(),
        suggest = suggest,
        onDraft = { typed ->
            if (!live) {
                val old = before ?: value
                before = old.takeIf { typed != null }
                onValueChange(typed ?: old)
            }
        },
        live = live,
        onEnter = {
            onSubmit?.invoke()
            onSubmit != null
        },
        trail = trailing,
    )
}

/** Small grey text beside a field: how the card prints it. */
@Composable
fun FieldNote(text: String, color: Color = Ditto.colors.onSurfaceVariant) = Text(text, color = color)

/**
 * A number, typed, dragged sideways or stepped with the arrow keys, that fills its field as far as it is along [range], with
 * [unit] after it. [axis] marks its left edge, for a place across or down. Past a [soft] range it can still be typed.
 */
@Composable
fun NumberField(
    value: Double,
    onChange: (Double) -> Unit,
    range: ClosedFloatingPointRange<Double>,
    modifier: Modifier = Modifier,
    unit: String? = null,
    decimals: Int = 0,
    step: Double = 1.0,
    axis: Color = Color.Unspecified,
    steppers: Boolean = false,
    soft: Boolean = false,
) = Number(value, onChange, modifier, unit, Limits(range.start, range.endInclusive, soft), decimals, step, axis, steppers)

/** A number in [range] that fills its field as far as it is along it, in [unit], shown [shownScale] times over: a 0-1 opacity as 0-100 %. */
@Composable
fun SliderField(
    value: Double,
    onChange: (Double) -> Unit,
    range: ClosedFloatingPointRange<Double>,
    modifier: Modifier = Modifier,
    unit: String? = null,
    shownScale: Double = 1.0,
    decimals: Int = 0,
) = Number(
    value * shownScale,
    { onChange(it / shownScale) },
    modifier.fillMaxWidth(),
    unit,
    Limits(range.start * shownScale, range.endInclusive * shownScale),
    decimals,
)

@Composable
private fun Number(
    value: Double,
    onChange: (Double) -> Unit,
    modifier: Modifier,
    unit: String?,
    limits: Limits,
    decimals: Int,
    step: Double = 1.0,
    axis: Color = Color.Unspecified,
    steppers: Boolean = false,
) = DittoNumberField(
    value.shown(decimals).toDouble(),
    onChange,
    LocalControlName.current,
    modifier.textFieldFocus(),
    unit?.let(::measureOf),
    onLive = onChange,
    limits = limits,
    step = step,
    decimals = decimals,
    axis = axis,
    steppers = steppers,
)

private fun measureOf(unit: String): Measure = when (unit) {
    "%" -> Measure.Percent
    "\u00b0" -> Measure.Degrees
    else -> Measure(unit, Kind.Other)
}

/** [this] with at most [decimals] places and no needless trailing zeros. */
fun Double.shown(decimals: Int): String = plainNumber(this, decimals)

/**
 * A colour, `#RRGGBB` or `#RRGGBBAA`; null is no colour of its own, and [emptyLabel] says in a tooltip what shows then. The shared
 * field reads "None" for that (EDITOR-220).
 */
@Composable
fun ColorField(value: String?, onChange: (String?) -> Unit, modifier: Modifier = Modifier, emptyLabel: String = "Design's own") {
    val set = { color: Color -> onChange(color.written()) }
    Tooltip(if (value == null) emptyLabel else "", modifier) {
        ColourField(
            value?.let(::parseColor)?.let { Paint.Solid(it) } ?: Paint.None,
            set,
            LocalControlName.current,
            Modifier.fillMaxWidth(),
            onLive = set,
            opacity = true,
            onNone = { onChange(null) },
        )
    }
}

// As a card's file has it: the opacity last, and only where it isn't whole.
private fun Color.written(): String {
    val argb = toArgb().toUInt().toString(HEX).padStart(RGBA_DIGITS, '0').uppercase()
    val opacity = argb.take(2)
    return "#" + argb.drop(2) + if (opacity == "FF") "" else opacity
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
