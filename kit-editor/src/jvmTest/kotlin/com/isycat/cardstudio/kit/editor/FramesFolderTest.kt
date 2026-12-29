package com.isycat.cardstudio.kit.editor

import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import toolkit.files.systemFiles
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FramesFolderTest {
    private val dir = createTempDirectory("frames").toFile()
    private val own = FilePath.of(File(dir, "own").path)
    private val repo = FilePath.of(File(dir, "repo").apply { mkdirs() }.path)

    private fun folder() = FramesFolder(own, holds = "frames", variable = "NO_SUCH_FRAMES")

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun `frames come from the chosen folder, then the plugin's own, the upscaled ones first`() {
        val frames = folder()
        assertEquals(listOf(own.resolve("assets-hq"), own.resolve("assets")), frames.folders())
        frames.chosen = repo
        assertEquals(listOf(repo, own).flatMap { listOf(it.resolve("assets-hq"), it.resolve("assets")) }, frames.folders())
        frames.chosen = own
        assertEquals(2, frames.folders().count { it.parent == own }, "The plugin's own folder is read once")
    }

    @Test
    fun `the chosen folder is kept, and only a folder of frames is one`() = runBlocking {
        folder().chosen = repo
        assertEquals(repo, folder().chosen)

        assertFalse(folder().holdsFrames(repo, systemFiles))
        File(dir, "repo/assets-hq/frames").mkdirs()
        assertTrue(folder().holdsFrames(repo, systemFiles))
    }

    @Test
    fun `the folder chosen in an earlier version still holds, until another is chosen`() {
        File(dir, "own").mkdirs()
        File(dir, "own/preferences.properties").writeText("#kept\ndir.frames=D\\:\\\\cards\\\\frames\nzoom=2\n")
        assertEquals("D:\\cards\\frames", folder().chosen?.text?.replace('/', '\\'))
        folder().chosen = repo
        assertEquals(repo, folder().chosen)
    }
}
