package com.isycat.cardstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.core.Arithmetic
import com.isycat.cardstudio.core.Units
import com.isycat.compose.components.ClassicButtonDefaults
import com.isycat.compose.components.Dropdown
import com.isycat.compose.components.DropdownOption
import com.isycat.compose.components.HoverTooltip
import kotlin.math.roundToInt

/*
 * The form controls of the side panel, built to one pattern so they line up: 32dp tall (dense, for a desktop panel),
 * 6dp corners, a 1dp outline, and their text in bodyMedium. Labels sit to the left in a fixed column (SettingRow).
 */

val ControlHeight = 32.dp
val ControlShape = RoundedCornerShape(6.dp)
internal val LabelWidth = 92.dp

/**
 * A labelled row of the side panel: [label] in the label column, followed there by [labelTrailing] (a small button),
 * and the control filling the rest.
 */
@Composable
fun SettingRow(
    label: String,
    modifier: Modifier = Modifier,
    labelTrailing: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.width(LabelWidth).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            labelTrailing?.invoke(this)
        }
        content()
    }
}

/** A note under a control, lined up with the controls rather than their labels. */
@Composable
fun SettingHint(text: String, error: Boolean = false) {
    Text(
        text,
        Modifier.padding(start = LabelWidth),
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Small grey text: counts, explanations. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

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
    val outline =
        when {
            isError -> colors.error
            focused -> colors.primary
            else -> colors.outline
        }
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
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(ControlHeight)
                    .border(if (focused || isError) 2.dp else 1.dp, outline, ControlShape)
                    .padding(start = 12.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty() && placeholder != null) {
                        Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1)
                    }
                    field()
                }
                trailing()
            }
        },
    )
}

/**
 * A length in millimetres, typed as a number or a sum (`63.5+4`). A sum stays in the field, shown with its result, and
 * goes to [onChange] as the formula, so its parts can be changed later; pressing Enter twice swaps it for the plain
 * result. [formula] is the sum the value was typed as, if it still stands. Values outside [min]..[max] aren't applied.
 * It can measure in another [unit], such as `%`.
 */
@Composable
fun MmField(
    value: Double,
    formula: String?,
    modifier: Modifier = Modifier,
    min: Double = Double.NEGATIVE_INFINITY,
    max: Double = Double.POSITIVE_INFINITY,
    unit: String = "mm",
    onChange: (mm: Double, formula: String?) -> Unit,
) {
    val stored = formula ?: value.plain()
    var text by remember { mutableStateOf(stored) }
    // The text Enter was last pressed on: Enter again, with nothing typed since, keeps just the result.
    var entered by remember { mutableStateOf<String?>(null) }
    // Outside changes (a mode switch, opening a project) replace the text unless it already says the same thing.
    LaunchedEffect(value, formula) { if (meaning(text) != value to formula) text = stored }
    val result = Arithmetic.evaluate(text)
    val valid = result != null && result >= min && result <= max
    val sum = valid && Arithmetic.isExpression(text)
    PanelField(
        value = text,
        onValueChange = {
            text = it
            entered = null
            val (mm, typed) = meaning(it)
            if (mm != null && mm >= min && mm <= max) onChange(mm, typed)
        },
        modifier = modifier,
        isError = !valid,
        onSubmit = {
            when {
                !valid -> text = stored
                sum && entered == text -> {
                    text = result.plain()
                    onChange(result, null)
                }
            }
            entered = text
        },
        onCancel = { text = stored },
        onFocusLost = {
            if (!valid) text = stored
            entered = null
        },
    ) {
        if (sum) {
            HoverTooltip(tooltip = { Tooltip("Press Enter twice to keep just the result") }) {
                Text(
                    "= ${result.plain()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
        }
        Text(unit, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A card's length, shown in mm and typed in mm or px: `63.5`, `63.5 mm`, `2825px`, or a sum of either; a bare number is
 * mm. [valuePx] is the length in sheet pixels, or null when the cards it's for differ, which shows "mixed". Lengths of
 * at least a pixel go to [onChange] as you type, in whole pixels.
 */
@Composable
fun LengthField(valuePx: Int?, modifier: Modifier = Modifier, onChange: (px: Int) -> Unit) {
    val stored = valuePx?.let { Units.simplestMm(it).plain() }.orEmpty()
    var text by remember { mutableStateOf(stored) }
    // Outside changes replace the text unless it already comes to the same pixel.
    LaunchedEffect(valuePx) { if (wholePx(text) != valuePx) text = stored }
    val px = lengthPx(text)
    val inPx = text.contains(PX, ignoreCase = true)
    val valid = (px != null && px.roundToInt() >= 1) || (text.isBlank() && valuePx == null)
    PanelField(
        value = text,
        onValueChange = {
            text = it
            wholePx(it)?.let(onChange)
        },
        modifier = modifier,
        placeholder = "mixed".takeIf { valuePx == null },
        isError = !valid,
        onSubmit = { text = stored },
        onCancel = { text = stored },
        onFocusLost = { text = stored },
    ) {
        val result =
            when {
                px == null -> null
                inPx -> "= ${Units.pxToMm(px).plain()} mm"
                Arithmetic.isExpression(text.replace(MM, "", ignoreCase = true)) -> "= ${Units.pxToMm(px).plain()}"
                else -> null
            }
        result?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1) }
        if (!inPx) Text("mm", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private const val PX = "px"
private const val MM = "mm"

/** What [text] in a [LengthField] comes to in sheet pixels: a number or sum in mm, or in px when it says "px". */
internal fun lengthPx(text: String): Double? {
    val px = text.contains(PX, ignoreCase = true)
    if (px && text.contains(MM, ignoreCase = true)) return null
    val value = Arithmetic.evaluate(text.replace(PX, "", ignoreCase = true).replace(MM, "", ignoreCase = true)) ?: return null
    return if (px) value else Units.mmToPx(value)
}

private fun wholePx(text: String): Int? = lengthPx(text)?.roundToInt()?.takeIf { it >= 1 }

/** What [text] in an [MmField] stands for: its value, and the text itself when it's a sum. */
private fun meaning(text: String): Pair<Double?, String?> = Arithmetic.evaluate(text) to text.trim().takeIf { Arithmetic.isExpression(it) }

/** A choice between a few options, as one pill split into segments; the chosen one is filled. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .height(ControlHeight)
            .clip(ControlShape)
            .border(1.dp, colors.outline, ControlShape)
            .selectableGroup(),
    ) {
        options.forEachIndexed { index, (option, label) ->
            if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(colors.outline))
            val chosen = option == selected
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (chosen) colors.secondaryContainer else Color.Transparent)
                    .selectable(selected = chosen, role = Role.RadioButton, onClick = { onSelect(option) })
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (chosen) colors.onSecondaryContainer else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** compose-lib's dropdown in the panel's style: the same height and corners, values in bodyMedium and the normal text colour. */
@Composable
fun <T> PanelDropdown(options: List<DropdownOption<T>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Dropdown(
        options = options,
        selected = selected,
        onSelect = onSelect,
        modifier = modifier.height(ControlHeight),
        colors = ClassicButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        contentPadding = PaddingValues(start = 12.dp, end = 6.dp),
        textStyle = MaterialTheme.typography.bodyMedium,
        shape = ControlShape,
    )
}

/** A number without a needless ".0", rounded to a hundredth, finer than a pixel at the print scale. */
fun Double.plain(): String {
    val rounded = Math.round(this * PLAIN_SCALE) / PLAIN_SCALE
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toBigDecimal().stripTrailingZeros().toPlainString()
}

private const val PLAIN_SCALE = 100.0
