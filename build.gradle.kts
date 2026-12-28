import org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenEnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnRootEnvSpec

// Root project for cardSTUDIO: :app (the application), :core (layout and export), :plugin-api (what plugins build against)
// and :example-plugin (the plugin shipped with the app). compose-lib comes from repo.isycat.com, in the
// version the editor host brings (gradle/host.gradle.kts).

// Plugin versions are declared here, once, so :app and :core share a single Kotlin Gradle plugin. The card plugins build
// on the same Kotlin, Compose, ktlint and detekt: build-logic/build.gradle.kts names them again and must stay in step.
plugins {
    kotlin("jvm") version "2.4.21" apply false
    kotlin("multiplatform") version "2.4.21" apply false
    kotlin("plugin.compose") version "2.4.21" apply false
    kotlin("plugin.serialization") version "2.4.21" apply false
    id("org.jetbrains.compose") version "1.13.0" apply false
    id("edu.sc.seis.launch4j") version "3.0.6" apply false
    id("org.jlleitschuh.gradle.ktlint") version "14.2.0" apply false
    id("io.gitlab.arturbosch.detekt") version "1.23.8" apply false
}

// Declared per project, not only in settings.gradle.kts: a plugin that adds its own project repository makes Gradle
// ignore the settings list for that project, and the Google/JogAmp artifacts then can't be found.
allprojects {
    repositories {
        google()
        mavenCentral()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
        maven("https://jogamp.org/deployment/maven")
        maven("https://jitpack.io")
        // The editor host and its frame (com.isycat:editor-module-*), which the app's window, tabs and documents run on.
        maven("https://repo.isycat.com") { content { includeGroupAndSubgroups("com.isycat") } }
    }
}

// After the repositories above, which it reads the host's packages from.
apply(from = "gradle/host.gradle.kts")

// Kotlin's browser build (the kit's modules) fetches Node.js, Yarn, Binaryen and the packages webpack needs the first
// time it runs: into this build's folder (build/tools), not the machine's Gradle home or Yarn's own cache, as the card
// plugins' settings plugin does for theirs. Node.js and Binaryen are set up for each project that builds for the browser,
// Yarn once for the build.
val tools = layout.buildDirectory.dir("tools")
allprojects {
    plugins.withType<WasmNodeJsPlugin> {
        the<WasmNodeJsEnvSpec>().installationDirectory.set(tools.map { it.dir("nodejs") })
    }
    plugins.withType<BinaryenPlugin> {
        the<BinaryenEnvSpec>().installationDirectory.set(tools.map { it.dir("binaryen") })
    }
}
plugins.withType<WasmYarnPlugin> {
    the<WasmYarnRootEnvSpec>().installationDirectory.set(tools.map { it.dir("yarn") })
}
tasks.matching { it.name == "kotlinWasmNpmInstall" }.configureEach {
    val npmRoot = layout.buildDirectory.dir("wasm")
    val cache = tools.map { it.dir("yarn-cache").asFile.invariantSeparatorsPath }
    doFirst {
        // Yarn reads its settings from the project it installs, Kotlin's package.json in build/wasm.
        npmRoot.get().asFile.resolve(".yarnrc").writeText("cache-folder \"${cache.get()}\"\n")
    }
}

// What the card plugins and the web app build with is published as well (build-logic's publish plugin, which says how).
listOf("card-files", "module-link", "module-loader", "module-entry", "kit-model", "kit-editor", "kit-testing", "plugin-api", "layered-export", "studio-shell").forEach {
    project(":$it") { apply(from = rootProject.file("build-logic/src/main/kotlin/com.isycat.cardstudio.publish.gradle.kts")) }
}

/** Where a module keeps code beyond src/main and src/test, for detekt: a multiplatform module's source sets, the app's test suites. */
val detektSources =
    listOf(
        "commonMain", "diskMain", "jvmMain", "nativeMain", "composeNativeMain", "linuxX64Main", "macosArm64Main", "mingwX64Main", "wasmJsMain", "commonTest", "jvmTest", "nativeTest",
        "testFixtures", "integrationTest", "screenshots", "zoomBenchmark",
    )
        .map { "src/$it/kotlin" }

// Lint for every module here. Both run as part of `check`:
// ktlint for formatting (style in .editorconfig), detekt for code smells (config/detekt/detekt.yml).
subprojects {
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
    apply(plugin = "io.gitlab.arturbosch.detekt")

    configure<org.jlleitschuh.gradle.ktlint.KtlintExtension> {
        version.set("1.8.0")
        coloredOutput.set(false) // the report files are read by people and scripts, not a terminal
    }
    configure<io.gitlab.arturbosch.detekt.extensions.DetektExtension> {
        buildUponDefaultConfig = true
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        parallel = true
        // Folders detekt doesn't look in by itself. Its rules that let tests off count the app's test suites as tests too
        // (config/detekt/detekt.yml).
        source.from(detektSources)
    }
    // There are no browser tests (the kit is tested on the desktop), so Compose's check of their setup has nothing to check.
    tasks.matching { it.name == "checkComposeUiTestConfigurationForWasmJs" }.configureEach { enabled = false }
    // `gradlew unitTest` runs every module's unit tests (seconds; the bar while working) and `gradlew lint` its ktlint
    // and detekt. `check` runs both, and whatever else a module verifies (the app's integration tests).
    tasks.register("unitTest") {
        group = "verification"
        description = "Runs the unit tests: no lint, integration, screenshot or browser runs"
        dependsOn(tasks.withType<Test>().matching { it.name == "test" || it.name == "jvmTest" })
    }
    tasks.register("lint") {
        group = "verification"
        description = "Runs ktlint and detekt"
        dependsOn("ktlintCheck", "detekt")
    }
    // detekt 1.23 must run on the Kotlin compiler it was built with; this build's Kotlin 2.4 would otherwise be
    // resolved into its classpath, and detekt refuses to start.
    configurations.matching { it.name == "detekt" }.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jetbrains.kotlin") useVersion(io.gitlab.arturbosch.detekt.getSupportedKotlinVersion())
        }
    }
}
