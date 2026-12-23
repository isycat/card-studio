package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isycat.cardstudio.kit.text.MarkupPart

/**
 * A text field for card text with icon markup, edited in place: tokens like `[psychic]`, `{T}` and `[2/blue]` show as
 * their [icons] unless the caret is inside them, when they show as the text they are. Clicking an icon puts the caret
 * inside it with its name selected (`[|psychic|]`), so typing replaces it; Backspace after an icon or Delete before it
 * removes the whole token. [singleLine] makes Enter call [onSubmit] instead of starting a new line; long text still
 * wraps, so nothing scrolls out of sight. Tab moves on to the next field. With a [picker], a button in the field offers
 * symbols to insert at the caret; with [pickerInline] too, the picker's menu is laid out under the field instead, always
 * open, for a field that's mostly symbols (a cost) edited where there's no room to open a menu (on the card).
 *
 * [parse] and [printed] are [IconLayout]'s: a game's markup, or its own reading of a typed field (a mana cost written
 * without brackets, `2wu`).
 *
 * [suggest] offers words for the one at the caret, listed under the field while it has focus: Up and Down move through
 * them, Enter or a click puts one in, and Escape closes the list until the text changes.
 */
@Composable
fun MarkupTextField(
    value: String,
    onValueChange: (String) -> Unit,
    icons: TokenIcons,
    parse: (String) -> List<MarkupPart>,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    placeholder: String? = null,
    picker: SymbolPicker? = null,
    pickerInline: Boolean = false,
    printed: (String, Int) -> Char = { text, i -> text[i] },
    suggest: ((text: String, caret: Int) -> List<Suggestion>)? = null,
    onSubmit: () -> Unit = {},
    onFocusLost: () -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var wasFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var held by remember { mutableStateOf(TextFieldValue(value)) }
    // The text belongs to the caller; the selection is ours. An outside change keeps the caret where it can.
    val field = if (held.text ==
        value
    ) {
        held
    } else {
        held.copy(text = value, selection = TextRange(held.selection.end.coerceAtMost(value.length)))
    }
    val layout = remember(value, field.selection, focused, icons) {
        IconLayout(value, field.selection.takeIf { focused }, icons, parse, printed)
    }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    // An icon pressed, to be selected once the field has placed its caret for the click.
    var pressedIcon by remember { mutableStateOf<TextRange?>(null) }
    val lines = if (layout.iconsOnly) IconsOnlyLines else IconLines
    val textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface, lineHeightStyle = lines)
    val iconSize = (textStyle.fontSize.value * ICON_SCALE).sp
    val textColor = colors.onSurface

    fun update(next: TextFieldValue) {
        held = next
        if (next.text != value) onValueChange(next.text)
    }

    // The text the suggestions were closed at (Escape, or a click elsewhere): they stay closed until it changes.
    var closedAt by remember { mutableStateOf<String?>(null) }
    val caret = field.selection.end.takeIf { focused && field.selection.collapsed }
    val offered =
        remember(field.text, caret, closedAt, suggest) {
            if (caret == null || closedAt == field.text) emptyList() else suggest?.invoke(field.text, caret).orEmpty()
        }
    var highlighted by remember(offered) { mutableStateOf(0) }
    var fieldWidth by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current

    // Puts [picked] (from the picker) in at the caret, over the selection.
    fun insert(picker: SymbolPicker, picked: String) {
        val at = field.selection
        // A word (a type's name, typed without brackets) needs a space from a word beside it.
        val before = field.text.getOrNull(at.min - 1)
        val after = field.text.getOrNull(at.max)
        val apart = picker.spaced && picked.first().isLetter()
        val insert = (if (apart && before != null && !before.isWhitespace()) " " else "") + picked +
            (if (apart && after != null && after.isLetter()) " " else "")
        val text = field.text.replaceRange(at.min, at.max, insert)
        update(TextFieldValue(text, TextRange(at.min + insert.length)))
        focusRequester.requestFocus()
    }

    fun accept(suggestion: Suggestion) {
        val (text, caret) = suggestion.applyTo(field.text)
        update(TextFieldValue(text, TextRange(caret)))
        focusRequester.requestFocus()
    }

    val inline = picker?.takeIf { pickerInline }
    val textField: @Composable (Modifier) -> Unit = { fieldModifier ->
        BasicTextField(
            value = field,
            onValueChange = ::update,
            singleLine = false,
            textStyle = textStyle,
            cursorBrush = SolidColor(colors.primary),
            interactionSource = interaction,
            visualTransformation = layout.transformation(iconSize, colors.primary),
            onTextLayout = { textLayout = it },
            modifier =
            fieldModifier
                .focusRequester(focusRequester)
                .textFieldFocus()
                .onFocusChanged {
                    if (wasFocused && !it.isFocused) onFocusLost()
                    wasFocused = it.isFocused
                }.onPreviewKeyEvent { event ->
                    suggestionKey(event, offered.size, highlighted)?.let { key ->
                        when (key) {
                            SuggestionKey.Close -> closedAt = field.text
                            SuggestionKey.Accept -> accept(offered[highlighted])
                            is SuggestionKey.Move -> highlighted = key.to
                        }
                        return@onPreviewKeyEvent true
                    }
                    val edit =
                        handleKey(
                            event,
                            field,
                            layout,
                            singleLine,
                            onSubmit = onSubmit,
                            onEscape = { focusManager.clearFocus() },
                            onTab = { back -> focusManager.moveFocus(if (back) FocusDirection.Previous else FocusDirection.Next) },
                        )
                    edit?.let { if (it != field) update(it) }
                    edit != null
                },
            decorationBox = { inner ->
                Box(Modifier.onSizeChanged { fieldWidth = with(density) { it.width.toDp() } }) {
                    SuggestionMenu(offered, highlighted, fieldWidth, ::accept, { closedAt = field.text }) {
                        IconText(it, icons, parse, printed, maxLines = 2)
                    }
                    FieldFrame(focused = focused, isError = false, multiLine = true) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.TopStart) {
                            if (value.isEmpty() && placeholder != null) Placeholder(placeholder)
                            Box(
                                Modifier
                                    .drawWithContent {
                                        drawContent()
                                        textLayout?.let { drawIcons(layout, it, textColor) }
                                    }.iconClicks(layout, { textLayout }) { pressedIcon = it }
                                    .pointerHoverIcon(PointerIcon.Text),
                            ) { inner() }
                        }
                        trailing()
                        if (picker != null && !pickerInline) SymbolButton(picker) { insert(picker, it) }
                    }
                }
            },
        )
    }
    if (inline == null) {
        textField(modifier)
    } else {
        Column(modifier) {
            textField(Modifier.fillMaxWidth())
            Box(Modifier.padding(top = 4.dp).testTag(INLINE_PICKER_TAG)) { inline.menu { insert(inline, it) } }
        }
    }
    // After the field has handled the click (placing the caret beside the icon), select the icon's name instead.
    LaunchedEffect(pressedIcon) {
        val range = pressedIcon ?: return@LaunchedEffect
        pressedIcon = null
        if (range.end <= value.length) {
            if (!focused) focusRequester.requestFocus()
            update(field.copy(selection = range))
        }
    }
}

/** Test tag of a [MarkupTextField]'s picker menu laid out under it (pickerInline). */
const val INLINE_PICKER_TAG = "inline-symbol-picker"

private const val ICON_SCALE = 1.2f

/**
 * The fields' lines. Icon blanks are set larger than the text ([ICON_SCALE]), and Skia from skiko 0.150 places every run of
 * a line by the line's alignment, so the alignment decides how much a line with an icon grows. These keep the lines the
 * height they had before: a line mixing text and icons at 0.52 matches at 100-200%, 250% and 300% display scale (Material's
 * centred 0.5 was a pixel taller at 125%; neither matches 225%), and a line of icons alone, aligned proportionally, is a
 * text line's height at every scale.
 */
private val IconLines = LineHeightStyle(LineHeightStyle.Alignment(0.52f), LineHeightStyle.Trim.None)
private val IconsOnlyLines = LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.None)

/**
 * [text] with its tokens drawn as their [icons], as a [MarkupTextField] shows it when the caret is elsewhere: for a
 * suggestion, a list entry or a tooltip. [parse] and [printed] are the field's.
 */
@Composable
fun IconText(
    text: String,
    icons: TokenIcons,
    parse: (String) -> List<MarkupPart>,
    printed: (String, Int) -> Char = { t, i -> t[i] },
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    maxLines: Int = Int.MAX_VALUE,
) {
    val layout = remember(text, icons) { IconLayout(text, null, icons, parse, printed) }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val color = style.color.takeOrElse { LocalContentColor.current }
    Text(
        layout.annotated((style.fontSize.value * ICON_SCALE).sp, MaterialTheme.colorScheme.primary),
        modifier.drawWithContent {
            drawContent()
            textLayout?.let { drawIcons(layout, it, color) }
        },
        style = style,
        maxLines = maxLines,
        onTextLayout = { textLayout = it },
    )
}

/**
 * The button a [MarkupTextField] shows to insert symbols: [label] as its tooltip and [icon] on it. [menu] lists what it
 * inserts (built from [SymbolMenu] and its groups), calling its argument with the text to put in at the caret. A
 * [spaced] picker's words (a type's name, typed without brackets) get a space from a word beside them.
 */
class SymbolPicker(
    val label: String,
    val icon: ImageVector,
    val spaced: Boolean = false,
    val menu: @Composable (onPick: (String) -> Unit) -> Unit,
)

@Composable
private fun SymbolButton(picker: SymbolPicker, onInsert: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.size(20.dp)) {
        Hover(picker.label) {
            Icon(
                picker.icon,
                picker.label,
                Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { open = true }
                    .pointerHoverIcon(PointerIcon.Hand)
                    .padding(1.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        PopupMenu(expanded = open, onDismissRequest = { open = false }) {
            picker.menu { token ->
                open = false
                onInsert(token)
            }
        }
    }
}

private fun KeyEvent.isEnter(): Boolean = key == Key.Enter || key == Key.NumPadEnter

/**
 * The edit [event] makes, where icons need it to differ from plain text: the arrows step into an icon rather than over
 * it, Backspace and Delete remove a whole icon, Enter submits a one-line field, Escape leaves and Tab (Shift+Tab) moves
 * on to the next (previous) field rather than typing a tab. Null leaves the key to the field.
 */
internal fun handleKey(
    event: KeyEvent,
    field: TextFieldValue,
    layout: IconLayout,
    singleLine: Boolean,
    onSubmit: () -> Unit = {},
    onEscape: () -> Unit = {},
    onTab: (backward: Boolean) -> Unit = {},
): TextFieldValue? {
    if (event.type != KeyEventType.KeyDown) return null
    if (fieldKey(event, singleLine, onSubmit, onEscape, onTab)) return field
    val caret = field.selection.end
    val collapsed = field.selection.collapsed
    val plain = !event.isShiftPressed && !event.isCtrlPressed && !event.isMetaPressed && !event.isAltPressed
    return when {
        !plain || !collapsed -> null
        event.key == Key.DirectionRight -> layout.iconAfter(caret)?.let { field.copy(selection = TextRange(caret + 1)) }
        event.key == Key.DirectionLeft -> layout.iconBefore(caret)?.let { field.copy(selection = TextRange(caret - 1)) }
        event.key == Key.Backspace -> layout.iconBefore(caret)?.let { field.without(it.token.range) }
        event.key == Key.Delete -> layout.iconAfter(caret)?.let { field.without(it.token.range) }
        else -> null
    }
}

/** Escape, Enter in a one-line field, and Tab: keys that act on the field rather than edit it. True when [event] was one. */
private fun fieldKey(event: KeyEvent, singleLine: Boolean, onSubmit: () -> Unit, onEscape: () -> Unit, onTab: (Boolean) -> Unit): Boolean {
    val bare = !event.isCtrlPressed && !event.isMetaPressed && !event.isAltPressed
    when {
        event.key == Key.Escape -> onEscape()
        singleLine && event.isEnter() -> onSubmit()
        event.key == Key.Tab && bare -> onTab(event.isShiftPressed)
        else -> return false
    }
    return true
}

private fun TextFieldValue.without(range: IntRange): TextFieldValue =
    TextFieldValue(text.removeRange(range), selection = TextRange(range.first))

/** Where each shown icon is drawn: centred on its blank, as tall as the line allows. */
internal fun iconRects(layout: IconLayout, text: TextLayoutResult): List<Pair<IconLayout.Shown, Rect>> = layout.shown.mapNotNull { shown ->
    if (shown.index >= text.layoutInput.text.length) return@mapNotNull null
    val box = text.getBoundingBox(shown.index)
    val line = text.getLineForOffset(shown.index)
    val lineHeight = text.getLineBottom(line) - text.getLineTop(line)
    val height = minOf(lineHeight * ICON_LINE_SHARE, box.width / shown.icon.aspect)
    val width = height * shown.icon.aspect
    shown to Rect(Offset(box.center.x - width / 2, box.center.y - height / 2), Size(width, height))
}

private const val ICON_LINE_SHARE = 0.9f

private fun DrawScope.drawIcons(layout: IconLayout, text: TextLayoutResult, tint: Color) {
    iconRects(layout, text).forEach { (shown, rect) -> shown.icon.draw(this, rect, tint) }
}

/** Reports a primary press on a shown icon as the range of its token's name, for the field to select. */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.iconClicks(layout: IconLayout, text: () -> TextLayoutResult?, onIcon: (TextRange) -> Unit): Modifier =
    pointerInput(layout) {
        awaitPointerEventScope {
            var pending: TextRange? = null
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull() ?: continue
                when (event.type) {
                    PointerEventType.Press -> {
                        pending =
                            if (event.buttons.isPrimaryPressed) {
                                text()?.let {
                                    iconRects(layout, it)
                                }?.firstOrNull { (_, rect) -> rect.inflate(2f).contains(change.position) }
                                    ?.let { (shown, _) -> TextRange(shown.token.inner.first, shown.token.inner.last + 1) }
                            } else {
                                null
                            }
                    }
                    PointerEventType.Release -> {
                        pending?.let(onIcon)
                        pending = null
                    }
                }
            }
        }
    }
