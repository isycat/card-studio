package com.isycat.cardstudio.kit.testing

import java.io.File

/** What draws a panel, a heading, a menu, a popup or a text field of our own; `(?<!class )` leaves a class of the same name out. */
private val OWN = listOf("floating", "FloatingContent", "Popup", "PanelHeading", "PanelTabs", "Splitter", "outerShadow", "BasicTextField")
    .associateWith { Regex("""(?<![\w])(?<!class )(?<!fun )$it\s*[({]""") }

/**
 * Where the main sources of the module the test runs in draw such a part themselves, as "File.kt: part". The panels, menus, text fields and
 * popups are the shared toolkit's (`com.isycat.compose.ditto`), given as `PanelSpec`, `Menu` and the like; what it lacks is
 * reported there. [allowed] are the finds that are the shared part used in its place.
 */
fun ownParts(allowed: Set<String> = emptySet()): List<String> {
    val sources = File("src/commonMain/kotlin").walkTopDown().filter { it.extension == "kt" }.toList()
    check(sources.isNotEmpty()) { "No sources in ${File("").absolutePath}" }
    return sources.flatMap { file ->
        val lines = file.readLines().map { it.trim() }
        val code = lines.filterNot { it.startsWith("*") || it.startsWith("/") || it.startsWith("import ") }
        val drawn = OWN.filterValues { part -> code.any(part::containsMatchIn) }.keys
        // The shared Panel laid out by hand: panels are PanelSpecs in the shared column.
        val panel = if ("import com.isycat.compose.ditto.Panel" in lines) setOf("Panel") else emptySet()
        (drawn + panel).map { "${file.name}: $it" }
    } - allowed
}
