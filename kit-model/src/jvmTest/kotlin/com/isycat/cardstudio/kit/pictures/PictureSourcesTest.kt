package com.isycat.cardstudio.kit.pictures

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PictureSourcesTest {
    private val sources = PictureSources()

    @Test
    fun `files and web addresses are told apart`() {
        assertTrue(sources.isFile("art/pikachu.png"))
        assertTrue(sources.isFile("""C:\art\x.png"""))
        assertFalse(sources.isFile(""))
        assertFalse(sources.isFile("https://example.com/x.png"))
        assertTrue(sources.isWeb("HTTPS://example.com/x.png"))
        assertTrue(sources.isWeb("http://example.com/x.png"))
        assertFalse(sources.isWeb("art/x.png"))
    }

    @Test
    fun `a relative path is read from the card's folder, a whole one as it is`() {
        val dir = File("cards").absoluteFile
        assertEquals(File(dir, "art/x.png").normalize(), sources.fileFor("art/../art/x.png", dir))
        assertEquals(File("art/x.png"), sources.fileFor("art/x.png", null))
        assertEquals(File("/home/x.png"), sources.fileFor("/home/x.png", dir))
        assertEquals(File("""C:\art\x.png"""), sources.fileFor("""C:\art\x.png""", dir))
        assertNull(sources.fileFor("https://example.com/x.png", dir))
    }

    @Test
    fun `a game's own kinds of picture are not files`() {
        val game = object : PictureSources() {
            override fun isFile(path: String) = super.isFile(path) && !path.startsWith("library:")
        }
        assertNull(game.fileFor("library:frame", null))
        assertEquals(File("x.png").absoluteFile.normalize().path, game.pathFor(File("./x.png")))
    }
}
