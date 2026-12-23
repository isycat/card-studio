package com.isycat.cardstudio.kit.editor

/**
 * Names of undo steps made from the keys edits are recorded under, where the edit gives no name: the kit's own keys
 * ("art-move:0" is "Move picture"), and otherwise the key's words ("evolves-from" is "Change evolves from"). Numbers in a
 * key (which picture, which move) are left out.
 */
object StepNames {
    fun of(key: Any?): String {
        val parts = key?.toString()?.split(':')?.filter { it.isNotBlank() && it.toIntOrNull() == null }.orEmpty()
        if (parts.isEmpty()) return History.UNNAMED
        return when (parts.first()) {
            "art-move" -> "Move picture"
            "art-scale" -> "Resize picture"
            "art" -> picture(parts.drop(1))
            else -> "Change " + parts.joinToString(" ") { words(it) }
        }
    }

    // A picture's own settings, as the picture list and its panel set them.
    private fun picture(properties: List<String>): String = when (properties.singleOrNull()) {
        "x", "y" -> "Move picture"
        "scale" -> "Resize picture"
        "rotation" -> "Rotate picture"
        "mirrored" -> "Mirror picture"
        "hidden" -> "Show or hide picture"
        "colour" -> "Reset picture colour"
        else -> "Change picture" + properties.joinToString("") { " " + words(it) }
    }

    /** [part] as words: `evolves-from` and `faceIcons` are "evolves from" and "face icons". */
    fun words(part: String): String = part
        .replace(Regex("([a-z])([A-Z])"), "$1 $2")
        .replace('-', ' ')
        .replace('_', ' ')
        .lowercase()
}
