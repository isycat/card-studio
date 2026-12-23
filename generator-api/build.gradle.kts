// The contract between a cardSTUDIO shell and the card generators in its tabs, for every platform: the desktop app, which
// loads each generator through its plugin (the plugin API's MicroApp, see kit-editor's GeneratorMicroApp), and the web
// app, which has them compiled in. Nothing in it is the desktop's own: no java.io.File, no AWT images.
plugins {
    kotlin("multiplatform")
    id("org.jetbrains.compose")
    kotlin("plugin.compose")
}

group = "com.isycat.cardstudio"

kotlin {
    jvmToolchain(21)
    compilerOptions {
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
        sourceSets.wasmJsMain.dependencies {
            api(compose.runtime)
            api(compose.ui)
        }
    }

    sourceSets {
        commonMain.dependencies {
            // The files a shell offers a generator (its folder, cards it writes).
            api(project(":kit-model"))
            // The shell provides Compose. Keys (Generator.onKeyEvent), menu icons (GeneratorMenuItem.icon) and card images
            // (GeneratorLayer.image) are Compose's.
            compileOnly(compose.runtime)
            compileOnly(compose.ui)
        }
    }
}
