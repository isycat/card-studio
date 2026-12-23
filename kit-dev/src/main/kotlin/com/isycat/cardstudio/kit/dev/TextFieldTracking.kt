package com.isycat.cardstudio.kit.dev

import java.io.File

/**
 * Finds text fields that don't tell the kit's TextFieldFocus when they have focus (Modifier.textFieldFocus), which the
 * browser's paste listener needs: a field that doesn't has its pastes taken for the card. For each repository's tests
 * to check its own sources with.
 */
object TextFieldTracking {
    private val FIELD = Regex("""\b(BasicTextField|OutlinedTextField|TextField|SearchField)\(""")

    /** The Kotlin sources under [root], tests and build output left out. */
    fun sources(root: File): List<File> = root.walkTopDown()
        .onEnter { it == root || (it.name != "build" && !it.name.startsWith(".")) }
        .filter { it.extension == "kt" && !it.path.contains("Test") }
        .toList()

    /** The text field calls in [files] whose arguments don't apply textFieldFocus(), as `file:line`. */
    fun untracked(files: List<File>): List<String> = files.flatMap { file ->
        val text = file.readText()
        FIELD.findAll(text).filterNot { call -> isDeclarationOrComment(text, call.range.first) }
            .filterNot { call -> "textFieldFocus()" in arguments(text, call.range.last) }
            .map { call -> "${file.path}:${lineOf(text, call.range.first)}" }
            .toList()
    }

    private fun lineOf(text: String, at: Int): Int = text.substring(0, at).count { it == '\n' } + 1

    // A field's own declaration, or a mention of it in a comment, isn't a call.
    private fun isDeclarationOrComment(text: String, at: Int): Boolean {
        val line = text.lineSequence().elementAt(lineOf(text, at) - 1).trimStart()
        return line.startsWith("fun ") || line.contains(" fun ") || line.startsWith("//") || line.startsWith("*")
    }

    // The call's arguments: from its opening parenthesis at [open] to the one that closes it.
    private fun arguments(text: String, open: Int): String {
        var depth = 0
        for (i in open until text.length) {
            when (text[i]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return text.substring(open, i)
            }
        }
        return text.substring(open)
    }
}
