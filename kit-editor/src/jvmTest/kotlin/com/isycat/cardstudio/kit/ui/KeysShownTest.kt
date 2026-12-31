package com.isycat.cardstudio.kit.ui

import com.isycat.cardstudio.kit.testing.keysInWords
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KeysShownTest {
    @Test
    fun `no text writes a key, which a keycap shows`() {
        val sources = File("src/commonMain/kotlin")
        assertTrue(sources.isDirectory, "the sources are where the test reads them")
        assertEquals(emptyList(), keysInWords(sources))
    }

    @Test
    fun `a key written in a text is found, and one a keycap shows is not`() {
        val written = listOf(
            """SmallIconButton("Reload (Ctrl+R)", icon)""",
            """Text("Enter to finish")""",
            """Tooltip("Press Enter twice")""",
            """Button("Show panels", tip = "Tab")""",
        )
        val shown = listOf(
            """SmallIconButton("Reload", icon, keys = listOf("Ctrl", "R"))""",
            """MenuItem("Reload", icon, "Ctrl+R")""",
            """Text("Enter a name")""",
            """val long = "${"a".repeat(LONG)}"""",
            "// Ctrl+R reloads.",
        )
        val folder = createTempDirectory().toFile()
        try {
            File(folder, "Panel.kt").writeText((written + shown).joinToString("\n"))
            assertEquals(written.map { "Panel.kt: $it" }, keysInWords(folder))
        } finally {
            folder.deleteRecursively()
        }
    }

    private companion object {
        const val LONG = 100_000
    }
}
