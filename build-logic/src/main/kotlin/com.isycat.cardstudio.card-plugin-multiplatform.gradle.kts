import com.isycat.cardstudio.gradle.CARD_STUDIO
import com.isycat.cardstudio.gradle.COMPOSE_LIB
import com.isycat.cardstudio.gradle.CardPluginExtension
import com.isycat.cardstudio.gradle.MergeJars
import com.isycat.cardstudio.gradle.PROVIDED_BY_APP
import com.isycat.cardstudio.gradle.ScreenshotsDir
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

// A card plugin's :plugin module, built for the desktop and the browser from the same code. On the desktop (jvm) it's
// the editor microapp, built as <name>.csplugin with everything it runs with inside it (its model and renderer, the kit,
// the layered export) but what cardSTUDIO already has; in the browser (wasmJs) it's the generator the web app compiles
// in. What only one of them does is in the plugin's jvmMain or wasmJsMain. `gradlew :plugin:run` opens the editor in a
// window of its own, with a stand-in for cardSTUDIO, for working on it; `gradlew :plugin:screenshots` renders its
// screens to build/screenshots for review. The plugin names itself and its DevMain in `cardPlugin { }`.
plugins {
    kotlin("multiplatform")
    id("org.jetbrains.compose")
    kotlin("plugin.compose")
    `maven-publish`
    id("com.isycat.cardstudio.publish")
}

val cardPlugin = extensions.create<CardPluginExtension>("cardPlugin")

kotlin {
    jvmToolchain(21)
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
    jvm()
    // The browser target only in the web app's build, which includes the plugin, or with -Pbrowser, to publish it (README).
    if (gradle.parent != null || hasProperty("browser")) {
        @OptIn(ExperimentalWasmDsl::class)
        wasmJs {
            browser {
                testTask { enabled = false }
            }
        }
        sourceSets.wasmJsMain.dependencies {
            api("com.isycat.compose:compose-lib:$COMPOSE_LIB")
            api(compose.runtime)
            api(compose.foundation)
            api(compose.ui)
            api(compose.material3)
            api(compose.materialIconsExtended)
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
        }
    }

    sourceSets {
        commonMain.dependencies {
            // The editor the card plugins share (panel controls, dialogs, undo) and the generator API.
            implementation("com.isycat.cardstudio:kit-editor:$CARD_STUDIO")
            // The shell provides these: cardSTUDIO when it loads the plugin, the web app it's compiled into.
            compileOnly("com.isycat.compose:compose-lib:$COMPOSE_LIB")
            compileOnly(compose.runtime)
            compileOnly(compose.foundation)
            compileOnly(compose.ui)
            compileOnly(compose.material3)
            compileOnly(compose.materialIconsExtended)
            compileOnly("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
        }
        jvmMain.dependencies {
            // The layered .psd and .afphoto export: cardSTUDIO's module, which the app doesn't ship itself.
            implementation("com.isycat.cardstudio:layered-export:$CARD_STUDIO")
            // cardSTUDIO provides these when it loads the plugin.
            compileOnly("com.isycat.cardstudio:plugin-api:$CARD_STUDIO")
            compileOnly(compose.desktop.currentOs)
        }
        jvmTest.dependencies {
            // The stand-in for cardSTUDIO, for `run` and the tests.
            implementation("com.isycat.cardstudio:kit-dev:$CARD_STUDIO")
            implementation("com.isycat.cardstudio:plugin-api:$CARD_STUDIO")
            implementation("com.isycat.compose:compose-lib:$COMPOSE_LIB")
            implementation(compose.desktop.currentOs)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(kotlin("test"))
            @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
            implementation(compose.uiTest)
        }
    }
}

// The .csplugin: the plugin's desktop classes (jvmJar), and everything its desktop side runs with but what cardSTUDIO
// already has, which is loaded from the app (its class loader is asked first). The desktop plugin by the name it always
// had: `gradlew :plugin:jar` builds build/libs/<name>.csplugin.
val jar by tasks.registering(MergeJars::class) {
    description = "Builds the desktop plugin, build/libs/<name>.csplugin"
    group = "build"
    jars.from(tasks.named("jvmJar"))
    // Resolved lazily: resolving at configuration time breaks the composite build with cardSTUDIO.
    jars.from(
        configurations.named("jvmRuntimeClasspath").flatMap { it.incoming.artifacts.resolvedArtifacts }.map { artifacts ->
            artifacts.filterNot { artifact ->
                val id = artifact.id.componentIdentifier.displayName
                PROVIDED_BY_APP.any { id.startsWith(it) }
            }.map { it.file }
        },
    )
    excludes.addAll("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/MANIFEST.MF", "META-INF/versions/**", "module-info.class")
    archiveFile.set(layout.buildDirectory.file(cardPlugin.name.map { "libs/$it.csplugin" }))
}
// Published too, as <group>:csplugin.
publishing.publications.create<MavenPublication>("csplugin") {
    artifactId = "csplugin"
    artifact(jar.flatMap { it.archiveFile }) { extension = "csplugin" }
}
// `assemble` and `build` also build the .csplugin.
tasks.named("assemble") { dependsOn(jar) }

val desktopTests = kotlin.jvm().compilations.getByName("test")

tasks.named<Test>("jvmTest") {
    useJUnitPlatform { excludeTags("screenshots") }
    maxHeapSize = "2g"
}

val screenshots by tasks.registering(Test::class) {
    description = "Renders the editor's screens to build/screenshots"
    group = "verification"
    testClassesDirs = desktopTests.output.classesDirs
    classpath = files(desktopTests.output.allOutputs, desktopTests.runtimeDependencyFiles)
    useJUnitPlatform { includeTags("screenshots") }
    jvmArgumentProviders += ScreenshotsDir(cardPlugin.name, layout.buildDirectory.dir("screenshots").map { it.asFile.absolutePath })
    maxHeapSize = "2g"
    outputs.upToDateWhen { false }
}

val run by tasks.registering(JavaExec::class) {
    description = "Opens the card editor in a window of its own, with a stand-in for cardSTUDIO"
    group = "application"
    classpath = files(desktopTests.output.allOutputs, desktopTests.runtimeDependencyFiles)
    mainClass.set(cardPlugin.devMain)
    jvmArgs("-Xmx4g")
}
