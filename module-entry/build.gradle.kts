// Makes an editor module a file of its own, which a program loads as it runs (module-loader): a native library on a desktop,
// a wasm program in a page.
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

    // What Compose's windows of Linux and Windows share.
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
        // Compose brings it, but not to code that several native targets share.
        nativeMain.dependencies {
            implementation("androidx.navigationevent:navigationevent:1.1.0")
        }
        nativeTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
