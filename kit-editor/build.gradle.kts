// What the card editor plugins share: the side panel's controls and fields, the text fields that show icon markup as
// icons, the dialogs, undo and redo, the editor's preferences and the start prompt. Each plugin bundles it into its
// .csplugin, like :layered-export, so a plugin and the exe it's installed in needn't come from the same build. The app
// must never depend on it: plugin classes are looked up in the app first, so an app copy would replace every plugin's own.
// Built for the desktop (jvm) and the browser (wasmJs): what only a desktop does (its file dialogs, clipboard, drops,
// showing a file in its folder) is in jvmMain, and the browser's ways of doing the same in wasmJsMain.
plugins {
    kotlin("multiplatform")
    id("org.jetbrains.compose")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
}

group = "com.isycat.cardstudio"

// The version the editor host brings (gradle/host.gradle.kts).
val composeLib: String by rootProject.extra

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
            // The web app has these anyway; a browser library has no shell to be given them by.
            api("com.isycat.compose:compose-lib:$composeLib")
            api(compose.runtime)
            api(compose.foundation)
            api(compose.ui)
            api(compose.material3)
            api(compose.materialIconsExtended)
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            implementation("org.jetbrains.kotlinx:kotlinx-browser:0.5.0")
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":kit-model"))
            api(project(":generator-api"))
            // The layered .psd and .afphoto export, on every platform.
            implementation(project(":layered-export"))
            // Card files (.cscard) for a shell without the desktop's own writer: the YAML library the app writes them with.
            implementation("com.charleskorn.kaml:kaml:0.104.0")
            // The shell provides these: cardSTUDIO when it loads a plugin, the web app it's compiled into.
            compileOnly("com.isycat.compose:compose-lib:$composeLib")
            compileOnly(compose.runtime)
            compileOnly(compose.foundation)
            compileOnly(compose.ui)
            compileOnly(compose.material3)
            compileOnly(compose.materialIconsExtended)
            compileOnly("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
        }
        jvmMain.dependencies {
            // The plugin API, for running a generator as a desktop plugin's microapp (GeneratorMicroApp).
            compileOnly(project(":plugin-api"))
            compileOnly(compose.desktop.currentOs)
        }
        jvmTest.dependencies {
            implementation(project(":plugin-api"))
            // The check that every text field tracks its focus (TextFieldTracking), shared with the card plugins' tests.
            implementation(project(":kit-dev"))
            implementation("com.isycat.compose:compose-lib:$composeLib")
            implementation(compose.desktop.currentOs)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(kotlin("test"))
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
            @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
            implementation(compose.uiTest)
        }
    }
}

tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
}
