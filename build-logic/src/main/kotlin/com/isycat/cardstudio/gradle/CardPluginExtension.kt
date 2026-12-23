package com.isycat.cardstudio.gradle

import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.process.CommandLineArgumentProvider

/** What a card plugin's :plugin module says about itself (`cardPlugin { }`) for `com.isycat.cardstudio.card-plugin-multiplatform`. */
interface CardPluginExtension {
    /** The plugin's short name: its file is `<name>.csplugin`, and its screenshot test reads `<name>.screenshotsDir`. */
    val name: Property<String>

    /** The class `run` starts, which opens the editor beside a stand-in for cardSTUDIO (its DevMain). */
    val devMain: Property<String>
}

/** Tells a card plugin's screenshot test where to write its pictures: `-D<name>.screenshotsDir=<dir>`. */
internal class ScreenshotsDir(
    @get:Input val name: Provider<String>,
    @get:Input val dir: Provider<String>,
) : CommandLineArgumentProvider {
    override fun asArguments(): List<String> = listOf("-D${name.get()}.screenshotsDir=${dir.get()}")
}
