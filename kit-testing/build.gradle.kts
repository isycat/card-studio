// What the tests of the kit and of the card plugins share, on the JVM: a program for an editor to run in, without a window.
plugins {
    kotlin("jvm")
    kotlin("plugin.compose")
}

kotlin {
    jvmToolchain(21)
}

group = "com.isycat.cardstudio"

dependencies {
    api(project(":kit-editor"))
    api(kotlin("test-junit5"))
    api("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    api("org.jetbrains.compose.ui:ui-test:1.13.0")
    // Skia's own library for this computer, in the version Compose brings.
    val system = System.getProperty("os.name").lowercase()
    val os = if (system.startsWith("windows")) {
        "windows"
    } else if ("mac" in system) {
        "macos"
    } else {
        "linux"
    }
    val processor = if (System.getProperty("os.arch") in setOf("aarch64", "arm64")) "arm64" else "x64"
    api("org.jetbrains.skiko:skiko-awt-runtime-$os-$processor:0.156.1")
}
