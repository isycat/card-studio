package com.isycat.cardstudio.kit.testing

import java.io.File

private const val KEY = "(Ctrl|Shift|Alt|Cmd|Enter|Esc|Escape|Tab|Space|Del|Delete|Backspace|F[0-9]+)"

// Possessive, so that a long text doesn't fill the stack.
private val text = Regex(""""(?:[^"\\]++|\\.)*+"""")

// "Reload (Ctrl+R)", "Ctrl+R", "Enter to finish", "Press Enter".
private val key = Regex("""\($KEY\b[^)]*\)|\b(Ctrl|Shift|Alt|Cmd) ?\+|"$KEY to\b|\b[Pp]ress $KEY\b""")

// A tooltip or a hint that is a key alone.
private val told = Regex("""\b(tip|tooltip|hint|about) = "$KEY"""")

/**
 * The lines under [sources] that write a key in a text, as "Reload (Ctrl+R)". A key is shown with the shared keycap: by a
 * control's `keys`, or by `Keycap`. Menu items take their shortcut as one text and are left out.
 */
fun keysInWords(sources: File): List<String> = sources.walk().filter { it.extension == "kt" }.flatMap { file ->
    file.readLines()
        .filterNot { it.trimStart().startsWith("*") || it.trimStart().startsWith("/") || "MenuItem(" in it }
        .filter { line -> told.containsMatchIn(line) || text.findAll(line).any { key.containsMatchIn(it.value) } }
        .map { "${file.name}: ${it.trim()}" }
}.toList()
