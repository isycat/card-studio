package com.isycat.cardstudio.kit.io

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BasicsStoreTest {
    // Kept in the build folder, and gone after each test.
    private val dir = File("build/tmp/basicsStoreTest").absoluteFile.also { it.deleteRecursively() }

    @AfterTest
    fun clean() {
        dir.deleteRecursively()
    }

    private val font = ByteArray(1300) { it.toByte() }
    private val bundle = bundle("game/fonts/a.ttf" to font, "game/marks/b.svg" to "<svg/>".encodeToByteArray())
    private val basics = Basics(hash(bundle), listOf("game/fonts/", "game/marks/"))
    private val asked = mutableListOf<String>()

    private fun store(
        answer: (String) -> ByteArray = {
            bundle
        },
    ) = BasicsStore(dir, "https://packs.example/") { asked.add(it).run { answer(it) } }

    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** A gzipped tar of [files], as the plugins' packBasics writes one. */
    private fun bundle(vararg files: Pair<String, ByteArray>): ByteArray {
        val tar = ByteArrayOutputStream()
        for ((path, bytes) in files) {
            val header = ByteArray(512)
            path.encodeToByteArray().copyInto(header)
            "%011o".format(bytes.size).encodeToByteArray().copyInto(header, 124)
            header[156] = '0'.code.toByte()
            tar.write(header)
            tar.write(bytes.copyOf((bytes.size + 511) / 512 * 512))
        }
        tar.write(ByteArray(1024))
        return ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(tar.toByteArray()) } }.toByteArray()
    }

    @Test
    fun `a bundle is downloaded once, and read from this computer from then on`() {
        assertNull(store().filesHere(basics))
        assertContentEquals(font, store().files(basics)["game/fonts/a.ttf"])
        assertEquals(listOf("https://packs.example/b/${basics.sha256}.bundle"), asked)
        val offline = store { throw IOException("offline") }
        assertEquals("<svg/>", offline.files(basics)["game/marks/b.svg"]?.decodeToString())
        assertEquals(1, asked.size)
    }

    @Test
    fun `a damaged download isn't kept`() {
        assertFailsWith<IOException> { store { bundle.copyOf(bundle.size - 1) }.files(basics) }
        assertEquals(emptyList(), dir.list().orEmpty().toList())
    }

    @Test
    fun `a damaged file is downloaded again`() {
        val file = store().file(basics)
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertContentEquals(font, store().files(basics)["game/fonts/a.ttf"])
        assertEquals(2, asked.size)
    }

    @Test
    fun `a failed download fails, and is tried again when next asked for`() {
        var online = false
        val store = store { if (online) bundle else throw IOException("offline") }
        assertFailsWith<IOException> { store.files(basics) }
        online = true
        assertContentEquals(font, store.files(basics)["game/fonts/a.ttf"])
    }

    @Test
    fun `a download removes the bundles nothing has read for a month`() {
        dir.mkdirs()
        val old = dir.resolve("old.bundle").apply { writeText("x") }.also { it.setLastModified(1_000) }
        val recent = dir.resolve("recent.bundle").apply { writeText("x") }
        store().files(basics)
        assertFalse(old.exists())
        assertTrue(recent.exists())
    }

    @Test
    fun `basics txt names the bundle and what's in it`() {
        val read = Basics.parse("# a comment\nsha256 ab12\nfolder game/fonts/\nfolder game/marks/\n")
        assertEquals("b/ab12.bundle", read.path)
        assertTrue("game/fonts/a.ttf" in read)
        assertFalse("game/designs.tsv" in read)
    }

    @Test
    fun `the addresses are this computer's settings, or none`() {
        dir.mkdirs()
        val file = dir.resolve("hosting.properties").apply { writeText("packsUrl=https://packs.example/\nsite=\n") }
        assertEquals("https://packs.example/", HostingSettings(file).packsUrl)
        assertNull(HostingSettings(file).site)
        assertNull(HostingSettings(dir.resolve("none")).packsUrl)
    }
}
