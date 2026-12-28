import com.isycat.cardstudio.gradle.CARD_STUDIO
import org.jetbrains.kotlin.gradle.plugin.mpp.DisableCacheInKotlinVersion
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeCacheApi
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType
import org.jetbrains.kotlin.gradle.plugin.mpp.SharedLibrary
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jetbrains.kotlin.konan.target.Family
import org.jetbrains.kotlin.konan.target.KonanTarget

// A card plugin's :module module: the plugin as a file of its own, which a program loads as it runs (cardSTUDIO's
// module-loader). `gradlew :module:packLinuxX64` makes build/packed/<plugin>-linux-x64.zip: a directory to put among the
// program's modules. The code here is one function, the module's entry; anything else in it is `internal`.
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
}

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
        val library = binaries.withType<SharedLibrary>().matching { it.buildType == NativeBuildType.RELEASE }
        val system = if (konanTarget.family == Family.MINGW) "windows-x64" else "linux-x64"
        tasks.register<Zip>("pack${name.replaceFirstChar(Char::uppercase)}") {
            group = "distribution"
            description = "Packs the module for $system"
            val plugin = rootProject.name.removePrefix("card-studio-").removeSuffix("-plugin")
            archiveFileName.set("$plugin-$system.zip")
            destinationDirectory.set(layout.buildDirectory.dir("packed"))
            library.all { from(linkTaskProvider.map { it.outputFile }) }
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

// A link takes minutes and most of a computer's memory, so `build` only compiles this; the pack tasks link.
afterEvaluate {
    tasks.named("assemble") { setDependsOn(tasks.withType<KotlinNativeCompile>()) }
}
