package com.isycat.cardstudio.kit.text

/** One piece of a text: plain [MarkupText] or a [MarkupToken], each with its range in the source. */
sealed interface MarkupPart {
    /** Where this part sits in the source string, brackets included for a token. */
    val range: IntRange
}

/** Plain text, with escapes already resolved (`\[` reads as `[`). */
data class MarkupText(val text: String, override val range: IntRange) : MarkupPart

/**
 * An icon token: [name] is what's between the brackets (`psychic` in `[psychic]`, `T` in `{T}`), and [argument] what
 * follows a colon in markup that reads one (`psychic` in `[type:psychic]`, with `type` the name). [inner] is the range
 * of the text between the brackets, which is what an editor selects when the icon is clicked. [curly] is true for one
 * written in curly brackets. A [bare] token is a word with no brackets at all, which only a game's own typed fields read
 * (`w` in the mana cost `2wu`); its [inner] is the whole word.
 */
data class MarkupToken(
    val name: String,
    override val range: IntRange,
    val curly: Boolean = false,
    val bare: Boolean = false,
    val argument: String? = null,
) : MarkupPart {
    val inner: IntRange get() = if (bare) range else (range.first + 1)..(range.last - 1)

    /** The token as written, brackets included. */
    val source: String get() {
        val body = if (argument == null) name else "$name$ARGUMENT$argument"
        return when {
            bare -> body
            curly -> "{$body}"
            else -> "[$body]"
        }
    }
}

/**
 * The inline icon markup card text is written in: an icon's name between square brackets (`[psychic]`, `[tap]`), or
 * between curly ones, as card databases write them (`{P}`, `{T}`). `\[` and `\{` are literal brackets. Which names
 * exist is up to each game, so a token nothing knows (`[bla]`) is shown as the text it is.
 *
 * A token's name is one line of letters, digits and [punctuation]; anything else inside the brackets (a nested bracket,
 * a newline) means they aren't a token. With [readsArgument], a colon splits a token into its name and an argument
 * (`[type:psychic]`).
 */
open class IconMarkup(private val punctuation: String, private val readsArgument: Boolean = false) {
    /** Splits [text] into plain runs and tokens. An unclosed or empty `[` or `{` is plain text. */
    fun parse(text: String): List<MarkupPart> {
        val parts = mutableListOf<MarkupPart>()
        val plain = StringBuilder()
        var plainStart = 0
        var i = 0
        fun flushPlain(end: Int) {
            if (plain.isNotEmpty()) parts += MarkupText(plain.toString(), plainStart until end)
            plain.clear()
            plainStart = end
        }
        while (i < text.length) {
            val c = text[i]
            when {
                c == ESCAPE && i + 1 < text.length && (text[i + 1] in BRACKETS || text[i + 1] == ESCAPE) -> {
                    plain.append(text[i + 1])
                    i += 2
                }
                c == '[' || c == '{' -> {
                    val close = tokenEnd(text, i)
                    if (close == null) {
                        plain.append(c)
                        i++
                    } else {
                        flushPlain(i)
                        parts += tokenOf(text.substring(i + 1, close), i..close, curly = c == '{')
                        i = close + 1
                        plainStart = i
                    }
                }
                else -> {
                    plain.append(c)
                    i++
                }
            }
        }
        flushPlain(text.length)
        return parts
    }

    /** The tokens in [text], in order. */
    fun tokens(text: String): List<MarkupToken> = parse(text).filterIsInstance<MarkupToken>()

    /** [text] with every token dropped and escapes resolved: what a search or a file name should see. */
    fun plainText(text: String): String = parse(text).filterIsInstance<MarkupText>().joinToString("") { it.text }

    /** [text] with its brackets and backslashes escaped, so it reads back as plain text. */
    fun escape(text: String): String = buildString {
        text.forEach { c ->
            if (c in BRACKETS || c == ESCAPE) append(ESCAPE)
            append(c)
        }
    }

    /**
     * The token whose brackets [offset] (a caret position) sits strictly inside, if any: after its `[` and before or at
     * its `]`. A caret just before the `[` or just after the `]` is outside it.
     */
    fun tokenAround(text: String, offset: Int): MarkupToken? =
        tokens(text).firstOrNull { offset > it.range.first && offset <= it.range.last }

    // A token's text between its brackets: `name`, or `name:argument` where arguments are read.
    private fun tokenOf(body: String, range: IntRange, curly: Boolean): MarkupToken {
        val colon = if (readsArgument) body.indexOf(ARGUMENT) else -1
        return if (colon < 0) {
            MarkupToken(body.trim(), range, curly)
        } else {
            MarkupToken(body.substring(0, colon).trim(), range, curly, argument = body.substring(colon + 1).trim())
        }
    }

    private fun tokenEnd(text: String, open: Int): Int? {
        val closing = if (text[open] == '{') '}' else ']'
        var j = open + 1
        while (j < text.length) {
            val c = text[j]
            if (c == closing) return if (j > open + 1 && text.substring(open + 1, j).isNotBlank()) j else null
            if (!(c.isLetterOrDigit() || c in punctuation)) return null
            j++
        }
        return null
    }

    private companion object {
        const val ESCAPE = '\\'
        const val BRACKETS = "[]{}"
    }
}

private const val ARGUMENT = ':'
