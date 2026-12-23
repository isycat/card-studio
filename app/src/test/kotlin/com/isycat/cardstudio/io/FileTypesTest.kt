package com.isycat.cardstudio.io

import com.isycat.cardstudio.plugin.MicroAppFileType
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FileTypesTest {
    private val exe = File("C:\\Apps\\card-studio.exe")

    /** projects are .cshproj; the older .chproj ones keep opening in cardSTUDIO from Explorer. */
    @Test
    fun `the sheet's files are projects, old and new, and cards, old and new`() {
        val associations = FileTypes.associations(FileTypes.sheet, exe)
        assertEquals(listOf("cshproj", "chproj", "cscard", "chcard"), associations.map { it.extension })
        assertEquals(listOf("Isycat.CardStudio.Project", "Isycat.CardStudio.Card"), associations.map { it.progId }.distinct())
        assertEquals(setOf(exe), associations.map { it.executable }.toSet())
    }

    @Test
    fun `a plugin tab's files are a type each, named as the tab names them`() {
        val types = FileTypes.of(listOf(MicroAppFileType("ptcgcard", "Pokemon Card")))
        assertEquals(listOf(FileType("ptcgcard", "Pokemon Card", "Isycat.CardStudio.ptcgcard")), types)
    }

    /** the offer covers every file: the sheet's, plugins and each card maker's, each once. */
    @Test
    fun `every file is the sheet's, plugins, and each tab's own, each once`() {
        val tabs = listOf(MicroAppFileType("ptcgcard", "Pokemon Card"), MicroAppFileType("CSCARD", "Not the sheet's"))
        assertEquals(
            listOf("cshproj", "chproj", "cscard", "chcard", "csplugin", "chplugin", "ptcgcard"),
            FileTypes.all(tabs).map { it.extension },
        )
        assertEquals("Isycat.CardStudio.Plugin", FileTypes.all(emptyList()).single { it.extension == "csplugin" }.progId)
    }

    @Test
    fun `nothing is asked of Windows without an exe`() {
        assertNull(FileTypes.windows { FileTypes.sheet }, "run from Gradle or a jar, there's no exe to open them")
    }
}
