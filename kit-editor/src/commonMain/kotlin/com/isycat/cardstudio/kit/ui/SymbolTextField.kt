package com.isycat.cardstudio.kit.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.isycat.cardstudio.kit.text.MarkupPart
import com.isycat.cardstudio.kit.text.MarkupToken
import com.isycat.compose.ditto.CaretOffer
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.Field
import com.isycat.compose.ditto.FieldButton
import com.isycat.compose.ditto.FieldCaret
import com.isycat.compose.ditto.InlineSymbol
import com.isycat.compose.ditto.Pick
import com.isycat.compose.ditto.PickGroup
import com.isycat.compose.ditto.PickerGrid
import com.isycat.compose.ditto.Popover
import com.isycat.compose.ditto.Side
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.TextArea

/**
 * A shared text field ([Field], or [TextArea] where it isn't [singleLine]) for card text with icon markup: tokens like
 * `[psychic]`, `{T}` and `[2/blue]` show as their [icons] unless the caret is inside them. The text is kept with each letter.
 *
 * [parse] finds the tokens (a game's markup, or its own reading of a typed field, as a mana cost written `2wu`), and
 * [printed] says how each other character shows (`x` as `×` in an amount). With a [picker], a button in the field offers
 * symbols to insert at the caret; with [pickerInline] they are laid out under the field instead. [suggest] offers words for
 * the one at the caret. Enter in one line calls [onSubmit], or without one closes the editor on the card it is in. Leaving the
 * field calls [onFocusLost].
 */
@Composable
fun SymbolTextField(
    value: String,
    onValueChange: (String) -> Unit,
    icons: TokenIcons,
    parse: (String) -> List<MarkupPart>,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    placeholder: String? = null,
    picker: SymbolPicker? = null,
    pickerInline: Boolean = false,
    printed: ((String, Int) -> Char)? = null,
    suggest: ((text: String, caret: Int) -> List<CaretOffer>)? = null,
    onSubmit: (() -> Unit)? = null,
    onFocusLost: () -> Unit = {},
) {
    val name = LocalControlName.current
    val submit = onSubmit ?: LocalFinishes.current
    val caret = remember { FieldCaret() }
    val symbols = remember(icons, parse) { { text: String -> inlineSymbols(text, icons, parse) } }
    val draw = remember(printed) { printed?.let(::Printed) ?: VisualTransformation.None }
    val inline = picker?.takeIf { pickerInline }
    val fieldModifier = (if (inline == null) modifier else Modifier.fillMaxWidth()).onLeaving(onFocusLost)
    val focus = LocalFocusManager.current
    // A shared field with symbols types a tab character for Tab. The words offered at the caret take Tab themselves.
    val leaves = Modifier.onPreviewKeyEvent { event ->
        val offers = suggest?.invoke(value, value.length).orEmpty().isNotEmpty()
        event.isTab && !offers && focus.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
    }
    val field = @Composable {
        if (singleLine) {
            Field(
                value,
                onValueChange,
                name,
                leaves.then(fieldModifier).textFieldFocus(),
                placeholder.orEmpty(),
                suggestAt = suggest,
                symbols = symbols,
                caret = caret,
                live = true,
                draw = draw,
                onEnter = {
                    submit?.invoke()
                    submit != null
                },
                trail = { if (picker != null && inline == null) SymbolButton(picker, caret) },
            )
        } else {
            TextArea(
                value,
                onValueChange,
                name,
                fieldModifier.textFieldFocus(),
                placeholder.orEmpty(),
                suggestAt = suggest,
                symbols = symbols,
                caret = caret,
                draw = draw,
                live = true,
                trail = { if (picker != null && inline == null) SymbolButton(picker, caret) },
            )
        }
    }
    if (inline == null) {
        field()
    } else {
        Column(modifier, Arrangement.spacedBy(Ditto.sizes.gap)) {
            field()
            Box(Modifier.testTag(INLINE_PICKER_TAG)) { SymbolGrid(inline, focused = false) { caret.insert(it, inline.spaced) } }
        }
    }
}

/** Test tag of a [SymbolTextField]'s symbols laid out under it (pickerInline). */
const val INLINE_PICKER_TAG = "inline-symbol-picker"

/** The tokens of [text] that stand for one of [icons], as [parse] finds them, for a shared text field to show as pictures. */
fun inlineSymbols(text: String, icons: TokenIcons, parse: (String) -> List<MarkupPart>): List<InlineSymbol> =
    parse(text).filterIsInstance<MarkupToken>().mapNotNull { token ->
        icons.resolve(token)?.let { InlineSymbol(token.range, it.painter, it.tinted, token.inner) }
    }

/** Shows each character as [printed] gives it, which is always one character for one. */
private class Printed(private val printed: (String, Int) -> Char) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val shown = CharArray(text.length) { printed(text.text, it) }.concatToString()
        return TransformedText(AnnotatedString(shown, text.spanStyles), OffsetMapping.Identity)
    }
}

/** Calls [then] when the keyboard leaves this field. */
@Composable
private fun Modifier.onLeaving(then: () -> Unit): Modifier {
    val now by rememberUpdatedState(then)
    var held by remember { mutableStateOf(false) }
    return onFocusChanged {
        if (held && !it.hasFocus) now()
        held = it.hasFocus
    }
}

/**
 * The symbols a [SymbolTextField] offers to insert: [groups] of texts to put in at the caret, made when they are first
 * shown, behind a button with [icon] whose tooltip is [label]. A [spaced] picker's words (a type's name, typed without
 * brackets) get a space from a word beside them.
 */
class SymbolPicker(
    val label: String,
    val spaced: Boolean = false,
    val icon: ImageVector = KitIcons.Symbol,
    val groups: () -> List<PickGroup<String>>,
)

/** [text] to insert, shown as [icon] over its [name], with what to type for it in its tooltip. [about] says more there. */
fun symbolPick(text: String, name: String, icon: FieldIcon, about: String = text): Pick<String> = Pick(text, name, about) {
    val tint = if (icon.tinted) ColorFilter.tint(Ditto.colors.onSurface) else null
    Image(icon.painter, null, Modifier.padding(horizontal = 6.dp).heightIn(max = PICK_HEIGHT), colorFilter = tint)
}

/** A letter to insert that keyboards lack, called [name]; [about] says what it is for. */
fun letterPick(letter: String, name: String, about: String): Pick<String> =
    Pick(letter, name, about) { Text(letter, style = Ditto.type.title, color = Ditto.colors.onSurface) }

@Composable
private fun SymbolGrid(picker: SymbolPicker, focused: Boolean, onPick: (String) -> Unit) {
    val groups = remember(picker) { picker.groups() }
    PickerGrid(groups, onPick, "Search symbols", focused = focused, columns = PICK_COLUMNS, height = PICKS_HEIGHT)
}

@Composable
private fun SymbolButton(picker: SymbolPicker, caret: FieldCaret) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.pastWithTab()) {
        FieldButton(picker.icon, picker.label) { open = !open }
        if (open) {
            Popover({ open = false }, Modifier.width(PICKS_WIDTH), side = Side.Left, clearOfPanel = true) {
                SymbolGrid(picker, focused = true) {
                    open = false
                    caret.insert(it, picker.spaced)
                }
            }
        }
    }
}

private const val PICK_COLUMNS = 4
private val PICK_HEIGHT = 26.dp
private val PICKS_WIDTH = 320.dp
private val PICKS_HEIGHT = 300.dp
