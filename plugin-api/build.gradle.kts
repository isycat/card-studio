// The contract between cardSTUDIO and its plugins (.csplugin jars): what a plugin is, and the microapps (tabs) and
// exporters it adds.
// Plugins compile against it without bundling it; the app provides it, and Compose, when it loads them.
plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    kotlin("plugin.compose")
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        // Members added to the interfaces later become real default methods, so plugins built against an older API
        // still load: without this, calling a member a plugin's class predates fails at run time.
        jvmDefault.set(org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode.ENABLE)
    }
}

dependencies {
    api(compose.runtime)
    // Keys (MicroApp.onKeyEvent) and menu icons (MicroAppMenuItem.icon).
    api(compose.ui)
}
