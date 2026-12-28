// Loads editor modules as a program runs, each a file of its own built apart from the program: a native library on a
// desktop, a wasm program in a page. The program sees each as an EditorExtension; the module's side is module-entry.
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
}

group = "com.isycat.cardstudio"

// The editor host's version (gradle/host.gradle.kts).
val editorHost: String by rootProject.extra

kotlin {
    jvmToolchain(21)
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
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

    // Linux and Windows show a module's documents in a child window, which macOS's Compose windows are not built for yet.
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("native") {
                group("composeNative") {
                    withLinuxX64()
                    withMingwX64()
                }
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":module-link"))
        }
        nativeMain.dependencies {
            implementation("com.isycat:toolkit-libraries:$editorHost")
        }
        nativeTest.dependencies {
            implementation(kotlin("test"))
            implementation(project(":module-entry"))
        }
    }
}
