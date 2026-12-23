package com.isycat.cardstudio.kit.editor

import com.isycat.cardstudio.kit.pictures.PictureSources
import org.jetbrains.skia.Surface
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.Image as SkiaImage

class PictureStoreTest {
    private data class Card(val art: List<String>)

    private class Store : PictureStore<Card>(PictureSources()) {
        val read = mutableListOf<String>()
        val forgotten = mutableListOf<String>()

        override fun sources(card: Card) = card.art

        override fun rename(card: Card, renames: Map<String, String>) = card.copy(art = card.art.map { renames[it] ?: it })

        override fun without(card: Card, sources: Set<String>) = card.copy(art = card.art - sources)

        override fun stored(src: String): SkiaImage? {
            read += src
            return null
        }

        override fun forgetStored(source: String) {
            forgotten += source
        }

        fun cachedOnly(key: String, bytes: ByteArray) = fetched(key, cached = { bytes }) { error("not fetched") }
    }

    private val dir = Files.createTempDirectory("pictures").toFile()
    private val png = Surface.makeRasterN32Premul(3, 2).makeImageSnapshot().encodeToData()!!.bytes

    @AfterTest
    fun tidy() {
        dir.deleteRecursively()
    }

    /** Replace picture… with a file called as the missing picture was opened the picker, then nothing. */
    @Test
    fun `a picture kept in memory is named as no picture on the card is`() {
        val store = Store()
        assertEquals("art-2.png", store.addPending("art.png", byteArrayOf(1), taken = listOf("art.png")))
        assertEquals("art.png", store.addPending("art.png", byteArrayOf(2)))
        assertEquals("art-3.png", store.addPending("art.png", byteArrayOf(3), taken = listOf("art-2.png")))
    }

    @Test
    fun `a pasted picture is kept under a name of its own until the card is saved`() {
        val store = Store()
        val first = store.addPending("art.png", png)
        val second = store.addPending("art.png", png)
        assertEquals("art.png", first)
        assertEquals("art-2.png", second)
        assertEquals(3, store.picture(first)?.width)
        assertTrue(store.isPending(first))
        assertFalse(store.canReload(first))
        assertNull(store.fileOf(first))

        val saved = store.writePending(Card(listOf(first, "kept.png")), File(dir, "pikachu.card"))
        val written = File(dir, "pikachu-art/art.png")
        assertEquals(listOf(written.absoluteFile.normalize().path, "kept.png"), saved.art)
        assertTrue(written.readBytes().contentEquals(png))
        assertEquals(dir, store.cardDir)
    }

    @Test
    fun `files are the game's to read, and reloading forgets them`() {
        val store = Store()
        store.cardDir = dir
        assertNull(store.picture("x.png"))
        assertEquals(listOf("x.png"), store.read)
        assertEquals(File(dir, "x.png"), store.fileOf("x.png"))
        val before = store.version
        store.reloadAll(Card(listOf("x.png", store.addPending("y.png", png))))
        assertEquals(listOf("x.png"), store.forgotten)
        assertEquals(before + 1, store.version)
    }

    @Test
    fun `a picture the game has cached is answered at once and kept`() {
        val store = Store()
        assertNotNull(store.cachedOnly("catalog:25", png))
        assertNotNull(store.cachedOnly("catalog:25", ByteArray(0)))
    }
}
