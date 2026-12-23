// The example plugin: one tab, "Example", showing how a .csplugin is made. Built as example.csplugin and shipped in
// the plugins folder beside the exe.
plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    kotlin("plugin.compose")
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    // cardSTUDIO provides all of these when it loads the plugin, so the plugin bundles only its own classes.
    compileOnly(project(":plugin-api"))
    compileOnly(compose.desktop.currentOs)
    compileOnly(compose.material3)
    compileOnly(compose.materialIconsExtended)
}

tasks.jar {
    archiveBaseName.set("example")
    archiveVersion.set("")
    archiveExtension.set("csplugin")
}
