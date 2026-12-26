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
        // LocalFile is an expected class: java.io.File itself on the desktop.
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

    sourceSets {
        // Skia, for the pictures cards draw (PictureCache): what Compose draws with, without Compose itself, so a renderer
        // that depends only on this module (PTCG's, which the web app uses without the editor) can share it. The version
        // Compose 1.13.0 brings; keep the two in step.
        commonMain.dependencies {
            // com.isycat.compose's build of it adds Linux and Windows (Kotlin/Native); elsewhere it is JetBrains' own.
            api("com.isycat.compose:skiko:0.156.1-4")
        }
        // The browser's ArrayBuffer, which Skia takes decoded pixels in (PictureDecoding); the version skiko brings.
        if (gradle.parent != null || hasProperty("browser")) {
            wasmJsMain.dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-browser:0.5.0")
            }
        }
        nativeMain.dependencies {
            // The computer's files, as the editor host reads and writes them.
            api("com.isycat:toolkit-files:$editorHost")
            // The system's web client, for the bundles.
            implementation("com.isycat:toolkit-shell:$editorHost")
            implementation("org.jetbrains.kotlinx:atomicfu:0.28.0")
        }
        jvmTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
}
