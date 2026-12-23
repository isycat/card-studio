// What the card editor plugins share below their editors, with no Compose dependency: the inline icon markup card text
// is written in, the files cards and their pictures are kept in, and the decoded pictures kept for drawing (on Skia). Bundled into each plugin like :layered-export (see
// :kit-editor), and never a dependency of the app. Built for the desktop (jvm) and the browser (wasmJs).
plugins {
    kotlin("multiplatform")
}

group = "com.isycat.cardstudio"

kotlin {
    jvmToolchain(21)
    compilerOptions {
        // LocalFile is an expected class: java.io.File itself on the desktop.
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
    jvm()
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
        // Compose 1.12.2 brings; keep the two in step.
        commonMain.dependencies {
            api("org.jetbrains.skiko:skiko:0.150.2")
        }
        // The browser's ArrayBuffer, which Skia takes decoded pixels in (PictureDecoding); the version skiko brings.
        if (gradle.parent != null || hasProperty("browser")) {
            wasmJsMain.dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-browser:0.5.0")
            }
        }
        jvmTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
}
