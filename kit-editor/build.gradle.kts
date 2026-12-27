// What the card editor plugins share: the editor's screen, its panels' controls and the text fields that show icon markup
// as icons, undo and redo, pictures and exports. A plugin's card file type is one of the editor module host's document
// types (CardEditorType), so its cards open in the tabs of any program built on that host.
// Built for Windows, Linux and macOS (Kotlin/Native), the browser (wasmJs) and the JVM, which the tests run on.
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
}

group = "com.isycat.cardstudio"

// The versions the editor host brings (gradle/host.gradle.kts).
val editorHost: String by rootProject.extra
val composeVersion = rootProject.extra["compose"] as String
val composeLib: String by rootProject.extra

kotlin {
    jvmToolchain(21)
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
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
        sourceSets.wasmJsMain.dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-browser:0.5.0")
        }
    }

    // Every target but the browser has a computer's files and clipboard.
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
        commonMain.dependencies {
            api(project(":kit-model"))
            api(project(":card-files"))
            // The layered .psd and .afphoto export.
            api(project(":layered-export"))
            api("com.isycat:editor-module-frame:$editorHost")
            api("com.isycat.compose:compose-lib-ditto:$composeLib")
            api("com.isycat.compose:foundation:$composeVersion")
            api("com.isycat.compose:ui:$composeVersion")
            // Card files (.cscard) are YAML.
            implementation("com.charleskorn.kaml:kaml:0.104.0")
        }
        jvmTest.dependencies {
            implementation(project(":kit-testing"))
            // Reads the card files the kit writes as cardSTUDIO does.
            implementation(project(":core"))
        }
    }
}

tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
}
