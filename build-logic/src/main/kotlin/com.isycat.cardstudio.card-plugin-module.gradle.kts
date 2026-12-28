import com.isycat.cardstudio.gradle.CARD_STUDIO
import com.isycat.cardstudio.gradle.SKIKO
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.plugin.mpp.DisableCacheInKotlinVersion
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeCacheApi
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType
import org.jetbrains.kotlin.gradle.plugin.mpp.SharedLibrary
import org.jetbrains.kotlin.gradle.targets.js.ir.DefaultIncrementalSyncTask
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.konan.target.Family
import org.jetbrains.kotlin.konan.target.KonanTarget

// A card plugin's :module module: the plugin as a file of its own, which a program loads as it runs (cardSTUDIO's
// module-loader). `gradlew :module:packLinuxX64` makes build/packed/<plugin>-linux-x64.zip: a directory to put among the
// program's modules. `packBrowser -Pbrowser` makes the one for a page: a wasm program, module.js and what it reads.
// The code here is one function, the module's entry; anything else in it is `internal`.
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
}

val plugin = rootProject.name.removePrefix("card-studio-").removeSuffix("-plugin")

kotlin {
    jvmToolchain(21)
    linuxX64()
    mingwX64()

    targets.withType<KotlinNativeTarget>().configureEach {
        binaries.sharedLib("module")
        binaries.all {
            // Linux programs link on Linux only: linked elsewhere, skiko's Linux bridges lose Skia's symbols.
            if (konanTarget == KonanTarget.LINUX_X64) {
                linkTaskProvider.configure { enabled = System.getProperty("os.name") == "Linux" }
                @OptIn(KotlinNativeCacheApi::class)
                disableNativeCache(
                    DisableCacheInKotlinVersion.`2_4_21`,
                    "skiko's linuxX64 klib embeds Skia's static archives, which its compiler cache does not link",
                )
            }
        }
        // The program exports Skia's functions too, and the system would give the module those instead of its own.
        if (konanTarget == KonanTarget.LINUX_X64) binaries.withType<SharedLibrary>().configureEach { linkerOpts("-Bsymbolic") }
        val library = binaries.withType<SharedLibrary>().matching { it.buildType == NativeBuildType.RELEASE }
        val system = if (konanTarget.family == Family.MINGW) "windows-x64" else "linux-x64"
        tasks.register<Zip>("pack${name.replaceFirstChar(Char::uppercase)}") {
            group = "distribution"
            description = "Packs the module for $system"
            archiveFileName.set("$plugin-$system.zip")
            destinationDirectory.set(layout.buildDirectory.dir("packed"))
            library.all { from(linkTaskProvider.map { it.outputFile }) }
            into(plugin)
        }
    }

    if (hasProperty("browser")) {
        @OptIn(ExperimentalWasmDsl::class)
        wasmJs {
            browser {
                commonWebpackConfig { outputFileName = "module.js" }
                testTask { enabled = false }
            }
            binaries.executable()
        }
        skikoRuntime()
        tasks.register<Zip>("packBrowser") {
            group = "distribution"
            description = "Packs the module for a page"
            archiveFileName.set("$plugin-browser.zip")
            destinationDirectory.set(layout.buildDirectory.dir("packed"))
            from(tasks.named("wasmJsBrowserDistribution"))
            into(plugin)
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation("com.isycat.cardstudio:module-entry:$CARD_STUDIO")
            implementation(project(":plugin"))
        }
    }
}

/** Puts Skia's own wasm runtime, in the version Compose brings, beside the compiled program for webpack to take in. */
fun skikoRuntime() {
    val runtime = configurations.create("wasmSkiko") {
        isCanBeConsumed = false
        isTransitive = false
    }
    dependencies.add(runtime.name, "org.jetbrains.skiko:skiko-wasm-js:$SKIKO:skiko-runtime")
    // Unpacked by the build's archive service, not the project, which a configuration-cached build can't keep.
    val archives = objects.newInstance<Archives>().operations
    val files = files(runtime.elements.map { jars -> jars.map { archives.zipTree(it.asFile).matching { include("*.mjs", "*.wasm") } } })
    tasks.withType<DefaultIncrementalSyncTask>().matching { it.name.startsWith("wasmJs") && "Executable" in it.name }
        .configureEach { from.from(files) }
}

abstract class Archives @Inject constructor(val operations: ArchiveOperations)

// A link takes minutes and most of a computer's memory, so `build` only compiles this; the pack tasks link.
afterEvaluate {
    tasks.named("assemble") { setDependsOn(tasks.withType<KotlinCompilationTask<*>>().matching { "Executable" !in it.name }) }
}
