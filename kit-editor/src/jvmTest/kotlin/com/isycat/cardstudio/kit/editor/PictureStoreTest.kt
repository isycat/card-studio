package com.isycat.cardstudio.kit.editor

import com.isycat.cardstudio.kit.testing.useComposeGraphics
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Surface
import toolkit.files.FilePath
import toolkit.files.systemFiles
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PictureStoreTest {
    private val dir = Files.createTempDirectory("pictures").toFile()
    private val folder = FilePath.of(dir.path)
    private val store = TestStore()

    private fun png(width: Int) = Surface.makeRasterN32Premul(width, 2).makeImageSnapshot().encodeToData()!!.bytes

    @BeforeTest
    fun graphics() = useComposeGraphics()

    @AfterTest
    fun tidy() {
        dir.deleteRecursively()
    }

    @Test
    fun `a picture kept in memory is named as no picture on the card is`() {
        assertEquals("art-2.png", store.addPending("art.png", byteArrayOf(1), taken = listOf("art.png")))
        assertEquals("art.png", store.addPending("art.png", byteArrayOf(2)))
        assertEquals("art-3.png", store.addPending("art.png", byteArrayOf(3), taken = listOf("art-2.png")))
    }

    @Test
    fun `a pasted picture is written beside the card when it's saved`() {
        val first = store.addPending("art.png", png(3))
        assertEquals(3, store.picture(first)?.width)
        assertTrue(store.isPending(first))
        assertFalse(store.canReload(first))
        assertNull(store.fileOf(first))

        val saved = runBlocking { store.writePending(TestCard("", listOf(first, "kept.png")), folder.resolve("pikachu.card"), systemFiles) }
        val written = folder.resolve("pikachu-art/art.png")
        assertEquals(listOf(TestFiles.pathFor(written), "kept.png"), saved.art)
        assertTrue(File(dir, "pikachu-art/art.png").readBytes().contentEquals(png(3)))
    }

    @Test
    fun `a file is read in the background, and again only when it's reloaded`() = runBlocking {
        File(dir, "x.png").writeBytes(png(3))
        store.cardDir = folder
        val before = store.version
        assertEquals(3, store.pictureOf("x.png")?.width)
        assertTrue(store.version > before, "the card is drawn again once it's read")

        File(dir, "x.png").writeBytes(png(5))
        assertEquals(3, store.pictureOf("x.png")?.width)
        store.reload("x.png")
        assertEquals(5, store.pictureOf("x.png")?.width)
    }

    @Test
    fun `a file that isn't there is missing, and one that isn't a picture is none`() = runBlocking {
        store.cardDir = folder
        File(dir, "notes.png").writeText("not a picture")
        assertNull(store.pictureOf("notes.png"))
        assertNull(store.pictureOf("gone.png"))
        assertEquals(listOf(folder.resolve("gone.png")), store.missing(listOf("gone.png", "notes.png", "https://example.com/a.png")))
    }

    @Test
    fun `a picture the game has cached is answered at once and kept`() {
        assertNotNull(store.cachedOnly("catalog:25", png(1)))
        assertNotNull(store.cachedOnly("catalog:25", ByteArray(0)))
    }
}
