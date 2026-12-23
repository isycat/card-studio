package com.isycat.cardstudio.gradle

/**
 * What cardSTUDIO already has when it loads a plugin, by the start of a library's id: Kotlin's own libraries, Compose
 * and coroutines. A .csplugin leaves them out; bundling them would load a second copy.
 */
val PROVIDED_BY_APP = listOf("org.jetbrains.kotlin", "org.jetbrains.kotlinx:kotlinx-coroutines", "org.jetbrains.compose", "org.jetbrains.skiko")
