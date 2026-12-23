package com.isycat.cardstudio.kit.editor

/** "Save changes to [title]?", asked before [then] would lose them. */
class UnsavedQuestion(val title: String, val then: () -> Unit)

enum class UnsavedChoice { SAVE, DISCARD, CANCEL }

/** Something that went wrong: a short [title] and what happened. */
data class Problem(val title: String, val detail: String)
