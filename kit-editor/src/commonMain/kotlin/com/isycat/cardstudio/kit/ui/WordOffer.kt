package com.isycat.cardstudio.kit.ui

/** A word a [MarkupTextField] offers in place of the one being typed: [text] replaces [replaces], and [detail] says what it is. */
data class WordOffer(val text: String, val replaces: IntRange, val detail: String? = null) {
    /** [field] with this put in and a space after it, and where the caret goes: after that space. */
    fun applyTo(field: String): Pair<String, Int> {
        val after = field.substring(replaces.last + 1)
        val start = replaces.first
        return field.substring(0, start) + text + (if (after.startsWith(" ")) after else " $after") to start + text.length + 1
    }
}
