package com.isycat.cardstudio.kit.editor

import toolkit.files.FilePath
import toolkit.files.Preferences
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CardPrefsTest {
    @Test
    fun `folders are kept by name for one game, and read back in the next run`() {
        val kept = Preferences(Files.createTempDirectory("prefs"))
        val frames = FilePath.of("/art/frames")
        CardPrefs(kept, "first").setFolder("frames", frames)
        assertEquals(frames, CardPrefs(kept, "first").folder("frames"))
        assertNull(CardPrefs(kept, "second").folder("frames"))
        CardPrefs(kept, "first").setFolder("frames", null)
        assertNull(CardPrefs(kept, "first").folder("frames"))
    }

    @Test
    fun `a program that keeps nothing has its choices until it closes`() {
        val prefs = CardPrefs(null, "game")
        prefs["panels"] = "folded"
        assertEquals("folded", prefs["panels"])
    }
}
