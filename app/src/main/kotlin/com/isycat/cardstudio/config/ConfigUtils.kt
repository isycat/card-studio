package com.isycat.cardstudio.config

import java.io.File

/**
 * Centralized utility for the user-writable config directory (`~/.cardstudio`).
 * All user-writable files should be accessed through this object.
 *
 * The app was called Card Render until 2026-10-20: the first time it runs as cardSTUDIO, the old `~/.cardrender` folder
 * is copied over, so the recent projects, last folders and plugin switches carry across. The old folder is left as it is.
 *
 * The [OVERRIDE_PROPERTY] system property points it elsewhere: the test task sets it to a fresh folder, so tests never
 * read or write the real one.
 */
object ConfigUtils {
    private const val CONFIG_DIR_NAME = ".cardstudio"
    private const val OLD_CONFIG_DIR_NAME = ".cardrender"
    private const val OVERRIDE_PROPERTY = "cardstudio.configDir"

    private val configDir: File by lazy {
        val override = System.getProperty(OVERRIDE_PROPERTY)?.trim().orEmpty()
        if (override.isNotEmpty()) return@lazy File(override).apply { mkdirs() }
        val home = File(System.getProperty("user.home"))
        val dir = File(home, CONFIG_DIR_NAME)
        val old = File(home, OLD_CONFIG_DIR_NAME)
        if (!dir.exists() && old.isDirectory) runCatching { old.copyRecursively(dir) }
        dir.mkdirs()
        dir
    }

    /** A file or directory within the config dir, ensuring parent directories exist. */
    fun getConfigFile(relativePath: String): File {
        val file = File(configDir, relativePath)
        file.parentFile?.mkdirs()
        return file
    }

    val preferencesFile: File by lazy { getConfigFile("preferences.properties") }
}
