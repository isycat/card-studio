package com.isycat.cardstudio.kit.editor

import java.io.File
import java.nio.file.Files
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PluginPrefsTest {
    private val dir = Files.createTempDirectory("prefs").toFile()
    private val file = File(dir, PluginPrefs.FILE_NAME)

    @Test
    fun `folders are kept by name, and read back by a new instance`() {
        val frames = File(dir, "frames").apply { mkdirs() }
        PluginPrefs(file, "test preferences").apply {
            cardDir = dir
            setFolder("frames", frames)
        }
        val read = PluginPrefs(file)
        assertEquals(dir, read.cardDir)
        assertEquals(frames.absoluteFile, read.folder("frames"))
        val stored = Properties().apply { file.inputStream().use { load(it) } }
        assertEquals(dir.absolutePath, stored.getProperty("dir.cards"))
        assertEquals(frames.absolutePath, stored.getProperty("dir.frames"))
        assertEquals("#test preferences", file.readLines().first())
    }

    @Test
    fun `a folder that has gone reads as none, and null forgets it`() {
        val gone = File(dir, "gone").apply { mkdirs() }
        val prefs = PluginPrefs(file).apply { artDir = gone }
        gone.delete()
        assertNull(PluginPrefs(file).artDir)
        prefs.artDir = null
        assertNull(Properties().apply { file.inputStream().use { load(it) } }.getProperty("dir.art"))
    }

    @Test
    fun `recent cards are newest first, once each, leaving out ones that have gone`() {
        val cards = (1..3).map { File(dir, "card$it.x").apply { writeText("") } }
        val prefs = PluginPrefs(file)
        cards.forEach(prefs::rememberCard)
        prefs.rememberCard(cards[0])
        cards[1].delete()
        assertEquals(listOf(cards[0], cards[2]).map { it.absoluteFile }, PluginPrefs(file).recentCards.map { it.absoluteFile })
    }
}
