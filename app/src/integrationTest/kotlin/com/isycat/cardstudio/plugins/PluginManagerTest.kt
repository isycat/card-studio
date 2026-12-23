package com.isycat.cardstudio.plugins

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.isycat.cardstudio.AppState
import com.isycat.cardstudio.config.PreferencesConfig
import com.isycat.cardstudio.host.StudioServices
import com.isycat.cardstudio.io.Dialogs
import com.isycat.cardstudio.ui.CardStudioTheme
import com.isycat.cardstudio.ui.PngExport
import com.isycat.cardstudio.ui.SheetView
import com.isycat.compose.ui.TitleBarTags
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** plugins are .csplugin jars, kept in a plugins folder beside the exe, adding tabs ("microapps"). */
@OptIn(ExperimentalTestApi::class)
class PluginManagerTest {
    private val example = File(System.getProperty("cardstudio.plugin.example"))
    private val dir = File(Files.createTempDirectory("plugins").toFile(), "plugins")
    private val plugins = PluginManager(dir)

    @Test
    fun `loading a plugin copies it into the plugins folder and adds its tab`() {
        val loaded = plugins.install(example).getOrThrow()

        assertEquals(File(dir, "example.csplugin"), loaded.file)
        assertTrue(loaded.file.isFile)
        assertEquals("Example", loaded.plugin.name)
        assertEquals(listOf("Example"), plugins.microApps.map { it.title })
        assertTrue(plugins.install(example).isFailure, "a plugin that's loaded isn't loaded twice")
    }

    /** export plugins join the export menu, or take the button with a high enough priority. */
    @Test
    fun `a plugin's exporters join the export menu by priority`() {
        plugins.install(example).getOrThrow()
        val prefs = PreferencesConfig(File(dir.parentFile, "preferences.properties"))
        val services = StudioServices(prefs, plugins, CoroutineScope(Dispatchers.Unconfined))
        val settings = services.settings
        val priorities = services.priorities

        val cardList = plugins.exporters.single()
        assertEquals("Export card list", cardList.exporter.label)
        assertEquals("Example 1.0", settings.sourceOf(cardList.exporter))
        assertEquals(listOf(PngExport.ID), settings.buttonExporters.map { it.id })

        priorities.set(cardList.exporter, 0.5)
        assertEquals(listOf(cardList.exporter.id, PngExport.ID), settings.buttonExporters.map { it.id }, "within 1: they share it")
        priorities.set(cardList.exporter, 1.0)
        assertEquals(listOf(cardList.exporter.id), settings.buttonExporters.map { it.id })
    }

    /** the eufyMake export is a plugin, high priority, so it takes the export button. */
    @Test
    fun `the shipped eufyMake export plugin takes the export button`() {
        plugins.install(File(System.getProperty("cardstudio.plugin.eufymake-export"))).getOrThrow()
        val prefs = PreferencesConfig(File(dir.parentFile, "preferences.properties"))
        val settings = StudioServices(prefs, plugins, CoroutineScope(Dispatchers.Unconfined)).settings

        val eufyMake = plugins.exporters.single().exporter
        assertEquals("Export to eufyMake", eufyMake.label)
        assertEquals(listOf(eufyMake), settings.buttonExporters)
    }

    /**
     * "export to eufymake has stopped working says something EOF error". A plugin's classes are
     * read from its jar when first used; with the jar in the plugins folder replaced meanwhile (a new version copied
     * over it), those reads failed. Each plugin loads from a copy of its own.
     */
    @Test
    fun `a plugin keeps working when its file is replaced while the app runs`() {
        val loaded = plugins.install(File(System.getProperty("cardstudio.plugin.eufymake-export"))).getOrThrow()
        loaded.file.writeBytes(ByteArray(EOF_BYTES) { it.toByte() })
        // The project writer's classes, not used yet, as the first export after the copy would need them.
        val writer = loaded.loader.loadClass("com.isycat.eufymake.EmpfFile")
        assertEquals("EmpfFile", writer.simpleName)
        assertTrue(loaded.loader.urLs.none { File(it.toURI()) == loaded.file }, "loaded from a copy, not the plugins folder's file")
    }

    @Test
    fun `a plugin whose export id is taken is refused`() {
        plugins.install(example).getOrThrow()
        val copy = File(dir.parentFile, "copy.csplugin").also { example.copyTo(it) }
        val refused = plugins.install(copy)
        assertTrue(refused.isFailure)
        assertTrue("already has the id" in refused.exceptionOrNull()?.message.orEmpty())
    }

    @Test
    fun `the plugins in the folder are loaded at start`() {
        dir.mkdirs()
        example.copyTo(File(dir, "example.csplugin"))

        assertEquals(emptyList(), plugins.loadAll())
        assertEquals(listOf("com.isycat.cardstudio.example"), plugins.microApps.map { it.id })
    }

    /** Every plugin that doesn't load is reported with why, for the startup log: switched off, or what it threw. */
    @Test
    fun `plugins switched off or failing are each reported`() {
        dir.mkdirs()
        ZipOutputStream(File(dir, "broken.csplugin").outputStream()).use { it.putNextEntry(ZipEntry("readme.txt")) }
        example.copyTo(File(dir, "off.csplugin"))
        val plugins = PluginManager(dir, disabled = mapOf("off.csplugin" to "Example 1.0"))
        val skipped = mutableListOf<String>()
        val failed = mutableListOf<Pair<String, Throwable>>()

        runBlocking {
            plugins.loadAllInBackground(onSkipped = { skipped += it.name }, onFailed = { file, cause ->
                failed +=
                    file.name to cause
            })
        }

        assertEquals(listOf("off.csplugin"), skipped)
        assertEquals(listOf("broken.csplugin"), failed.map { it.first })
        assertTrue(failed.single().second.message.orEmpty().isNotEmpty())
    }

    /**
     * cardSTUDIO "should open instantly". The window opens first and the plugins load behind it,
     * saying which one is loading, with a broken one reported rather than stopping the rest.
     */
    @Test
    fun `the plugins can load behind the open window, one at a time, saying which`() {
        dir.mkdirs()
        ZipOutputStream(File(dir, "broken.csplugin").outputStream()).use { it.putNextEntry(ZipEntry("readme.txt")) }
        example.copyTo(File(dir, "example.csplugin"))
        val heard = mutableListOf<PluginLoading>()

        val failed = runBlocking { plugins.loadAllInBackground(onLoading = { heard += it }) }

        assertEquals(listOf("broken" to 0, "example" to 1), heard.map { it.name to it.done })
        assertEquals(listOf(2, 2), heard.map { it.count })
        assertTrue(failed.single().startsWith("broken.csplugin: "), "got: $failed")
        assertEquals(listOf("com.isycat.cardstudio.example"), plugins.microApps.map { it.id })
        assertNull(plugins.loading, "nothing's loading once it's done")
    }

    /** Plugins are .csplugin since 2026-10-23 (isycat); the ones built before as .chplugin keep loading. */
    @Test
    fun `plugins built as chplugin, before the rename, still load`() {
        dir.mkdirs()
        example.copyTo(File(dir, "Example.CHPLUGIN"))

        assertEquals(emptyList(), plugins.loadAll())
        assertEquals(listOf("Example.CHPLUGIN"), plugins.loaded.map { it.file.name })

        plugins.remove(plugins.loaded.single().file).getOrThrow()
        val elsewhere = File(dir.parentFile, "example.chplugin").also { example.copyTo(it) }
        assertEquals(File(dir, "example.chplugin"), plugins.install(elsewhere).getOrThrow().file, "Load plugin… takes one too")
    }

    /** where a plugin is there as both, its .csplugin is the one loaded, and nothing loads twice. */
    @Test
    fun `a plugin there as both csplugin and chplugin loads once, from its csplugin`() {
        dir.mkdirs()
        example.copyTo(File(dir, "example.chplugin"))
        example.copyTo(File(dir, "example.csplugin"))

        assertEquals(emptyList(), plugins.loadAll())

        assertEquals(listOf("example.csplugin"), plugins.loaded.map { it.file.name })
        assertEquals(listOf("example.csplugin"), plugins.entries.map { it.file.name })
        assertEquals(listOf("Example"), plugins.microApps.map { it.title })
        val again = plugins.install(File(dir, "example.chplugin")).exceptionOrNull()
        assertEquals("example.csplugin is already loaded; remove it first to replace it", again?.message)
    }

    @Test
    fun `a jar that names no plugin is refused, and not kept`() {
        val empty = File(dir.parentFile, "empty.csplugin")
        ZipOutputStream(empty.outputStream()).use { it.putNextEntry(ZipEntry("readme.txt")) }

        val failure = plugins.install(empty).exceptionOrNull()

        assertTrue(failure?.message.orEmpty().contains("doesn't name"), "got: ${failure?.message}")
        assertFalse(File(dir, "empty.csplugin").exists())
        assertEquals(emptyList(), plugins.loaded)
    }

    @Test
    fun `removing a plugin takes its tab away and deletes it`() {
        val loaded = plugins.install(example).getOrThrow()

        plugins.remove(loaded.file).getOrThrow()

        assertEquals(emptyList(), plugins.microApps)
        assertFalse(loaded.file.exists())
    }

    @Test
    fun `a plugin switched off stays in the folder, unloaded, and is remembered`() {
        var remembered = mapOf<String, String>()
        val plugins = PluginManager(dir) { remembered = it }
        val loaded = plugins.install(example).getOrThrow()

        plugins.setEnabled(loaded.file, false).getOrThrow()

        assertEquals(emptyList(), plugins.microApps)
        assertTrue(loaded.file.isFile)
        assertEquals(mapOf("example.csplugin" to "Example 1.0"), remembered)
        val entry = plugins.entries.single()
        assertFalse(entry.enabled)
        assertEquals("Example 1.0", entry.label)

        val restarted = PluginManager(dir, remembered)
        assertEquals(emptyList(), restarted.loadAll())
        assertEquals(emptyList(), restarted.loaded, "a plugin switched off isn't loaded at start")
        assertEquals(listOf("Example 1.0"), restarted.entries.map { it.label })

        restarted.setEnabled(loaded.file, true).getOrThrow()
        assertEquals(listOf("Example"), restarted.microApps.map { it.title })
        assertTrue(restarted.disabled.isEmpty())
    }

    @Test
    fun `a plugin that won't load is listed with the reason`() {
        dir.mkdirs()
        ZipOutputStream(File(dir, "broken.csplugin").outputStream()).use { it.putNextEntry(ZipEntry("readme.txt")) }

        assertEquals(1, plugins.loadAll().size)

        val entry = plugins.entries.single()
        assertTrue(entry.enabled)
        assertTrue(entry.error.orEmpty().contains("doesn't name"), "got: ${entry.error}")
    }

    private companion object {
        // A file's worth of other bytes, as a different version would be.
        const val EOF_BYTES = 4096
    }
}
