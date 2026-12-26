// Layered picture files (.psd and .afphoto) written from RGBA layers, with no Compose dependency: the card editor plugins
// export their cards through it, one named layer per part of the card. Built for the desktop (jvm), where LayeredFiles
// writes them to disk, and for the browser (wasmJs), where the editor downloads the bytes LayeredDocuments makes.
plugins {
    kotlin("multiplatform")
}

group = "com.isycat.cardstudio"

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

    sourceSets {
        jvmMain.dependencies {
            // Zstandard in pure Java (no native library), for the .afphoto archive's entries.
            implementation("io.airlift:aircompressor:0.27")
        }
        jvmTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
    // `-PlayeredOut=<folder>` writes sample files there, to check with other readers.
    providers.gradleProperty("layeredOut").orNull?.let { systemProperty("layered.out", it) }
    // `-PbrowserTemplate=<file>` writes the Affinity template the browser reads there (see BrowserFilesTest).
    providers.gradleProperty("browserTemplate").orNull?.let { systemProperty("layered.browserTemplate", it) }
}
