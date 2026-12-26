import java.util.Base64

// Layered picture files (.psd and .afphoto) written from RGBA layers, with no Compose dependency: the card editor plugins
// export their cards through it, one named layer per part of the card. Built for Windows, Linux and macOS
// (Kotlin/Native), the browser (wasmJs) and the JVM, which the tests run on.
plugins {
    kotlin("multiplatform")
}

group = "com.isycat.cardstudio"

// The Affinity document the .afphoto files are made from, as a constant: a native program has no resources.
val affinityTemplate by tasks.registering {
    val template = layout.projectDirectory.file("template/template.afphoto")
    val sources = layout.buildDirectory.dir("generated/template")
    inputs.file(template)
    outputs.dir(sources)
    doLast {
        val lines = Base64.getEncoder().encodeToString(template.asFile.readBytes()).chunked(120)
        val file = sources.get().file("com/isycat/cardstudio/layered/afphoto/AffinityTemplate.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            |package com.isycat.cardstudio.layered.afphoto
            |
            |import kotlin.io.encoding.Base64
            |
            |/** An empty document as Affinity Photo saves it. */
            |internal object AffinityTemplate {
            |    val bytes: ByteArray by lazy { Base64.decode(TEXT.joinToString("")) }
            |
            |    private val TEXT = listOf(
            |${lines.joinToString("\n") { "        \"$it\"," }}
            |    )
            |}
            |
            """.trimMargin(),
        )
    }
}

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
        commonMain { kotlin.srcDir(affinityTemplate) }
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
