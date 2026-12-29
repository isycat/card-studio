package com.isycat.cardstudio.gradle

import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest

/**
 * What every module of a card plugin is built for: Windows, Linux and macOS (Kotlin/Native), the browser, and the JVM,
 * which most tests run on. The browser is left out of a plugin's own build unless `-Pbrowser` asks for it, as it downloads
 * tools of its own; a build that includes the plugin has it.
 *
 * Native tests draw with the instructions every processor has, as the JVM does: the faster ones round differently, and tests
 * that compare pixels would depend on the computer they run on.
 */
fun Project.cardTargets() {
    tasks.withType(KotlinNativeTest::class.java).configureEach { environment("SKIKO_CPU", "baseline") }
    targets()
}

private fun Project.targets() = configure<KotlinMultiplatformExtension> {
    jvmToolchain(JAVA)
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }
    jvm()
    linuxX64()
    mingwX64()
    macosArm64()
    if (gradle.parent != null || hasProperty("browser")) {
        @OptIn(ExperimentalWasmDsl::class)
        wasmJs {
            browser { testTask { enabled = false } }
        }
    }
}

private const val JAVA = 21

/** The version of Skia's Kotlin library that Compose brings. */
const val SKIKO = "0.156.1"

/** Skia's own library for this computer, which tests on the JVM draw with. */
val SKIKO_RUNTIME: String = run {
    val system = System.getProperty("os.name").lowercase()
    val os = if (system.startsWith("windows")) "windows" else if ("mac" in system) "macos" else "linux"
    val processor = if (System.getProperty("os.arch") in setOf("aarch64", "arm64")) "arm64" else "x64"
    "org.jetbrains.skiko:skiko-awt-runtime-$os-$processor:$SKIKO"
}
