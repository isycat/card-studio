// What the card editor plugins share below their editors, with no Compose dependency: the inline icon markup card text
// is written in, the files cards and their pictures are kept in, and the decoded pictures kept for drawing (on Skia).
// Built for Windows, Linux and macOS (Kotlin/Native), the browser (wasmJs) and the JVM, which the tests run on.
plugins {
    kotlin("multiplatform")
}

group = "com.isycat.cardstudio"

// The editor host's version (gradle/host.gradle.kts).
val editorHost: String by rootProject.extra

kotlin {
    jvmToolchain(21)
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
    jvm()
    linuxX64()
    mingwX64()
    macosArm64()
    // The browser target only in the web app's build, which includes this one, or with -Pbrowser, to publish it (README).
    if (gradle.parent != null || hasProperty("browser")) {
        @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
        wasmJs {
            browser {
                testTask { enabled = false }
            }
        }
    }

    // Every target but the browser reads a computer's files.
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("disk") {
                withJvm()
                group("native")
            }
        }
    }

    sourceSets {
        // Skia, for the pictures cards draw (PictureCache): what Compose draws with, without Compose itself, so a renderer
        // that depends only on this module (PTCG's, which the web app uses without the editor) can share it. The version
        // Compose 1.13.0 brings; keep the two in step.
        commonMain.dependencies {
            // com.isycat.compose's build of it adds Linux and Windows (Kotlin/Native); elsewhere it is JetBrains' own.
            api("com.isycat.compose:skiko:0.156.1-4")
            // The files a program reads and writes, as the editor host has them.
            api("com.isycat:toolkit-files:$editorHost")
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
        }
        // The browser's ArrayBuffer, which Skia takes decoded pixels in (PictureDecoding); the version skiko brings.
        if (gradle.parent != null || hasProperty("browser")) {
            wasmJsMain.dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-browser:0.5.0")
            }
        }
        getByName("diskMain").dependencies {
            // The system's web client, for the bundles.
            implementation("com.isycat:toolkit-shell:$editorHost")
        }
        nativeMain.dependencies {
            implementation("org.jetbrains.kotlinx:atomicfu:0.28.0")
        }
        jvmTest.dependencies {
            implementation(kotlin("test"))
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
        }
    }
}

tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
}
