// What a program that prints cards (dittoPRINT) and the card editors know of each other: a card file as the pictures it
// is printed from, and what an editor asks the program for. No drawing code and no controls.
// Built for Windows, Linux and macOS (Kotlin/Native), the browser (wasmJs) and the JVM, which the tests run on.
plugins {
    kotlin("multiplatform")
}

group = "com.isycat.cardstudio"

// The editor host's version (gradle/host.gradle.kts).
val editorHost: String by rootProject.extra
val composeVersion = rootProject.extra["compose"] as String

kotlin {
    jvmToolchain(21)
    jvm()
    linuxX64()
    mingwX64()
    macosArm64()
    // The browser target only in a build that includes this one, or with -Pbrowser, to publish it (README).
    if (gradle.parent != null || hasProperty("browser")) {
        @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
        wasmJs {
            browser {
                testTask { enabled = false }
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            // FileDocumentType, which a card file type is one of.
            api("com.isycat:editor-module-api-ui:$editorHost")
            // For all that is built on this: the host brings an older one.
            api("com.isycat.compose:ui:$composeVersion")
        }
    }
}
