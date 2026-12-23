package com.isycat.cardstudio.kit.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.isycat.cardstudio.kit.text.MarkupPart
import com.isycat.cardstudio.kit.text.MarkupToken

/**
 * How a text with icon markup is shown while it's edited: each token the caret isn't inside is one blank, icon-wide
 * character that the field draws its icon over; the token holding the caret shows as the text it is, so it can be
 * edited. A token with no icon is always text. [parse] finds the tokens (a game's markup, or its own reading of a
 * typed field), [icons] says which icon each stands for, and [printed] says how each other character shows (`x` as `×`
 * in an amount).
 *
 * The shown text is as long as the source: a token's blank is followed by invisible, zero-width [FILLER]s for the rest
 * of its characters. Compose's desktop text input looks the caret up in the shown text without mapping it, so a shown
 * text shorter than the source throws once the caret is past its end.
 */
class IconLayout(
    val text: String,
    selection: TextRange?,
    icons: TokenIcons,
    parse: (String) -> List<MarkupPart>,
    private val printed: (String, Int) -> Char = { t, i -> t[i] },
) {
    /** A token shown as its icon, with where it sits in the shown text. */
    class Shown(val token: MarkupToken, val icon: FieldIcon, val index: Int)

    /** The tokens shown as icons, in order. */
    val shown: List<Shown>

    /** Tokens that have an icon but show as text because the caret is in them. */
    val editing: List<MarkupToken>

    private val toShown: IntArray
    private val toSource: IntArray
    private val display: String

    /** Whether the shown text is icon blanks alone: no text, and no fillers (every token shown is one character long). */
    val iconsOnly: Boolean get() = display.isNotEmpty() && display.all { it == ICON_CHAR }

    init {
        val parts = parse(text)
        val shownTokens = mutableListOf<Shown>()
        val editingTokens = mutableListOf<MarkupToken>()
        // Offsets are the same in both texts except inside a token shown as its icon, which they leave by its end.
        val forward = IntArray(text.length + 1) { it }
        val back = IntArray(text.length + 1) { it }
        val out = StringBuilder(text.length)
        for (part in parts) {
            val known = (part as? MarkupToken)?.let(icons::resolve)
            val beingEdited = part is MarkupToken && known != null && selection != null && part.holds(selection)
            if (beingEdited) editingTokens += part
            val icon = known.takeUnless { beingEdited }
            if (part is MarkupToken && icon != null) {
                val range = part.range
                for (o in range.first + 1..range.last) {
                    forward[o] = range.last + 1
                    back[o] = range.last + 1
                }
                out.append(ICON_CHAR)
                repeat(range.last - range.first) { out.append(FILLER) }
                shownTokens += Shown(part, icon, range.first)
            } else {
                out.append(text, part.range.first, part.range.last + 1)
            }
        }
        toShown = forward
        toSource = back
        display = out.toString()
        shown = shownTokens
        editing = editingTokens
    }

    /** The shown text: icon blanks sized by [iconSize] (in the field's font units) and tokens being edited tinted [tokenColor]. */
    fun annotated(iconSize: TextUnit, tokenColor: Color): AnnotatedString = buildAnnotatedString {
        var at = 0
        val iconsAt = shown.associateBy { it.index }
        while (at < display.length) {
            val icon = iconsAt[at]
            if (icon != null) {
                withStyle(iconBlank(iconSize, icon.icon.aspect)) { append(ICON_CHAR) }
                withStyle(FillerStyle) { append(display, at + 1, icon.token.range.last + 1) }
                at = icon.token.range.last + 1
                continue
            }
            val c = printed(text, at)
            val inToken = editing.any { at in it.range }
            if (inToken) withStyle(SpanStyle(color = tokenColor)) { append(c) } else append(c)
            at++
        }
    }

    val offsetMapping: OffsetMapping =
        object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = toShown[offset.coerceIn(0, text.length)]

            override fun transformedToOriginal(offset: Int): Int = toSource[offset.coerceIn(0, text.length)]
        }

    /** Shows [text] as [annotated]; any other text (one the field holds for a moment before this layout is redone) as it is. */
    fun transformation(iconSize: TextUnit, tokenColor: Color): VisualTransformation = VisualTransformation { source ->
        if (source.text ==
            text
        ) {
            TransformedText(annotated(iconSize, tokenColor), offsetMapping)
        } else {
            TransformedText(source, OffsetMapping.Identity)
        }
    }

    /** The shown icon whose token ends just before [offset] (the caret right after it), if any. */
    fun iconBefore(offset: Int): Shown? = shown.firstOrNull { it.token.range.last + 1 == offset }

    /** The shown icon whose token starts at [offset] (the caret right before it), if any. */
    fun iconAfter(offset: Int): Shown? = shown.firstOrNull { it.token.range.first == offset }

    companion object {
        /** An em space: a blank exactly one em wide in practically every font. */
        const val ICON_CHAR = '\u2003'

        /** A word joiner: drawn as nothing, no wider than nothing, and never a place to break a line. */
        const val FILLER = '\u2060'

        // Letter spacing would widen even a zero-width character.
        private val FillerStyle = SpanStyle(color = Color.Transparent, letterSpacing = 0.sp)
        private const val ICON_GAP = 0.15f

        /** The style that makes an [ICON_CHAR] as wide as an icon of [aspect] at [iconSize], plus a hair either side. */
        fun iconBlank(iconSize: TextUnit, aspect: Float): SpanStyle =
            // An em space is one em wide; letter spacing widens it to the icon's own width.
            SpanStyle(color = Color.Transparent, fontSize = iconSize, letterSpacing = (aspect - 1f + ICON_GAP).em)

        /**
         * Whether [selection]'s caret or anchor sits inside this token's brackets, or between a bare word's letters. A
         * bare word that's exactly what's selected shows as text too, as a clicked icon selects its word.
         */
        fun MarkupToken.holds(selection: TextRange): Boolean {
            val inside = range.first + 1..range.last
            return selection.start in inside || selection.end in inside ||
                (bare && selection.min == range.first && selection.max == range.last + 1)
        }
    }
}
