// cardSTUDIO's shell, for the desktop app and the web app alike: the theme (colours, shapes, the bundled Roboto), the new
// tab screen and the order of the title bar's tabs. The app depends on it; the kit and the plugins don't.
plugins {
    kotlin("multiplatform")
    id("org.jetbrains.compose")
    kotlin("plugin.compose")
}

group = "com.isycat.cardstudio"

// The version the editor host brings (gradle/host.gradle.kts).
val composeLib: String by rootProject.extra

kotlin {
    jvmToolchain(21)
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
        commonMain.dependencies {
            api("com.isycat.compose:compose-lib:$composeLib")
            api(compose.runtime)
            api(compose.foundation)
            api(compose.ui)
            api(compose.material3)
            implementation(compose.materialIconsExtended)
        }
        jvmTest.dependencies {
            implementation(kotlin("test"))
            implementation(compose.desktop.currentOs)
            @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
            implementation(compose.uiTest)
        }
    }
}

tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
}
