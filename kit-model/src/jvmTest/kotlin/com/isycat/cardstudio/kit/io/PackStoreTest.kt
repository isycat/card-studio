package com.isycat.cardstudio.kit.io

import com.isycat.cardstudio.kit.pictures.SiteLoading
import com.isycat.cardstudio.kit.platform.PackManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import toolkit.files.Disk
import toolkit.files.FilePath
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PackStoreTest {
    private val dir: FilePath = Disk.temporaryDirectory("packs")
    private val asked = Collections.synchronizedList(ArrayList<String>())

    @Volatile
    private var online = true
    private val site = mapOf(
        "https://packs.test/m/game.tsv" to
            "${PackManifest.key("a/w.png")}\to/1.png\n${PackManifest.key("b.png")}\to/1.png\n${PackManifest.key("c")}\tn/+1 c.svg\n",
        "https://packs.test/o/1.png" to "one",
        "https://packs.test/n/%2B1%20c.svg" to "plus",
    )

    private fun store() = PackStore(dir, "https://packs.test") { address ->
        asked += address
        site[address]?.takeIf { online }?.encodeToByteArray()
    }

    @AfterTest
    fun clear() {
        java.nio.file.Path.of(dir.text).toFile().deleteRecursively()
        SiteLoading.reached(true)
    }

    private fun PackStore.text(path: String) = runBlocking { file("game", path)?.decodeToString() }

    @Test
    fun `a file is fetched once, however many names it has`() {
        val store = store()
        assertEquals(emptyList(), asked)
        assertEquals("one", store.text("a/w.png"))
        assertEquals("one", store.text("b.png"))
        assertEquals("plus", store.text("c"))
        assertNull(store.text("none.png"))
        assertEquals(site.keys.toList(), asked)
    }

    @Test
    fun `many cards asking at once share a download`() = runBlocking {
        val store = store()
        List(20) { async(Dispatchers.Default) { store.file("game", "b.png") } }.awaitAll()
        assertEquals(2, asked.size)
    }

    @Test
    fun `what was fetched is there without the packs`() {
        store().text("b.png")
        online = false
        assertEquals("one", store().text("a/w.png"))
        assertEquals(1, asked.count { it.endsWith("1.png") })
    }

    @Test
    fun `without the packs it says so, and asks again when told to`() = runBlocking {
        online = false
        val file = async(Dispatchers.Default) { store().file("game", "b.png") }
        assertEquals(1, SiteLoading.state.first { !it.reached }.files)
        online = true
        SiteLoading.retry()
        assertEquals("one", file.await()?.decodeToString())
        assertEquals(SiteLoading.State(), SiteLoading.state.first { it.files == 0 })
    }
}
