package com.isycat.cardstudio.kit.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PackManifestTest {
    /** As card-studio-web's :packs writes the keys: the same answers there, or the site's files aren't found. */
    @Test
    fun `a name's key is the FNV-1a hash of its UTF-8`() {
        assertEquals("af63dc4c8601ec8c", PackManifest.key("a"))
        assertEquals("c279a6e0d36453d2", PackManifest.key("cdn.example.net/web/frames/basic.webp"))
    }

    /** no duplicates in the bucket. Two names of one picture are one file, each name still found. */
    @Test
    fun `every name the pack has leads to its file, duplicates to the one file`() {
        val manifest =
            PackManifest.parse(
                listOf(
                    "# cardSTUDIO pack manifest",
                    "${PackManifest.key("crowns/a.png")}\to/0a1b.png",
                    "${PackManifest.key("crowns/new/a.png")}\to/0a1b.png",
                    "${PackManifest.key("library.tsv")}\tmtg/library.tsv",
                ).joinToString("\n"),
            )
        assertEquals("o/0a1b.png", manifest.fileFor("crowns/a.png"))
        assertEquals("o/0a1b.png", manifest.fileFor("crowns/new/a.png"))
        assertEquals("mtg/library.tsv", manifest.fileFor("library.tsv"))
        assertNull(manifest.fileFor("crowns/b.png"))
    }

    // Pieces end at whole lines, wherever their size falls.
    @Test
    fun `a manifest longer than a piece is read whole`() {
        val names = (0 until 5_000).map { "layers/$it.webp" }
        val text = "# a comment\n" + names.joinToString("\n") { "${PackManifest.key(it)}\to/$it" }
        var pieces = 0
        val manifest = PackManifest.parse(text) { pieces++ }
        assertTrue(pieces > 1)
        names.forEach { assertEquals("o/$it", manifest.fileFor(it)) }
    }
}
