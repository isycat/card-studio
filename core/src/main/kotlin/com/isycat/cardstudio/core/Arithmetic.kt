package com.isycat.cardstudio.core

/**
 * Evaluates the arithmetic people type into number fields, like `63.5+4` or `(210 - 3*63.5) / 2`: + - * / (also × ÷),
 * brackets, unary minus, and decimals with a point or a comma.
 */
object Arithmetic {
    /** The value of [text], or null when it isn't a complete expression (or divides by zero). */
    fun evaluate(text: String): Double? {
        val parser = Parser(text.replace(',', '.').replace('×', '*').replace('÷', '/'))
        if (parser.input.isBlank()) return null
        val value = runCatching { parser.sum() }.getOrNull() ?: return null
        return value.takeIf { parser.atEnd && it.isFinite() }
    }

    /** True when [text] is more than a plain number, so showing its result is worthwhile. */
    fun isExpression(text: String): Boolean = text.trim().toDoubleOrNull() == null && evaluate(text) != null

    // Spaces may sit between numbers and operators but not inside a number, so "2 3" is an error rather than 23.
    private class Parser(val input: String) {
        private var pos = 0
        val atEnd: Boolean get() = skipSpaces() == input.length

        private fun skipSpaces(): Int {
            while (pos < input.length && input[pos].isWhitespace()) pos++
            return pos
        }

        fun sum(): Double {
            var value = product()
            while (!atEnd && input[pos] in "+-") value = if (input[pos++] == '+') value + product() else value - product()
            return value
        }

        private fun product(): Double {
            var value = unary()
            while (!atEnd && input[pos] in "*/") value = if (input[pos++] == '*') value * unary() else value / unary()
            return value
        }

        private fun unary(): Double = when {
            atEnd -> error("Expected a number")
            input[pos] == '-' -> -(also { pos++ }.unary())
            input[pos] == '+' -> also { pos++ }.unary()
            input[pos] == '(' -> {
                pos++
                val value = sum()
                check(!atEnd && input[pos] == ')') { "Missing )" }
                pos++
                value
            }
            else -> number()
        }

        private fun number(): Double {
            val start = pos
            while (!atEnd && (input[pos].isDigit() || input[pos] == '.')) pos++
            return input.substring(start, pos).toDouble()
        }
    }
}
