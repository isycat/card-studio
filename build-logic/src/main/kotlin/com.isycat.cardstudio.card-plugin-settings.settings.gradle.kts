import com.isycat.cardstudio.gradle.fromPackages
import com.isycat.cardstudio.gradle.isycatPackages
import org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenEnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnRootEnvSpec

// A card plugin's settings: where its Gradle plugins and libraries come from, and cardSTUDIO as an included build, so
// the plugin compiles against the plugin API, the kit and compose-lib of the app it will be loaded into, with no
// publishing step. cardSTUDIO is checked out beside the plugin (../card-studio) unless `-PcardStudioDir=<path>` says
// where; the plugin's settings include this build from the same place. With `fromPackages=true` it's the published
// packages instead (isycatPackages), and no checkout is needed.

pluginManagement {
    repositories {
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
        google()
        gradlePluginPortal()
        mavenCentral()
    }
}

// The fallback list. The lint plugin declares these for every project as well, because a plugin that adds a project
// repository makes Gradle ignore this list for that project. Keep the two in step.
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
        maven("https://jogamp.org/deployment/maven")
        isycatPackages(providers)
    }
}

val cardStudioDir = providers.gradleProperty("cardStudioDir").getOrElse("../card-studio")

if (!providers.fromPackages()) {
    // compose-lib, cardSTUDIO's submodule, is included here before cardSTUDIO (which includes it too, and then shares this
    // one): Kotlin's browser build only finds the builds a library comes from one level down, not in a build nested in another.
    includeBuild("$cardStudioDir/compose-lib") {
        dependencySubstitution {
            substitute(module("com.isycat.compose:compose-lib")).using(project(":"))
        }
    }

    includeBuild(cardStudioDir) {
        // Named for itself, not for its folder, which can be anything (and must not clash with this build-logic's).
        name = "card-studio"
        dependencySubstitution {
            substitute(module("com.isycat.cardstudio:plugin-api")).using(project(":plugin-api"))
            substitute(module("com.isycat.cardstudio:layered-export")).using(project(":layered-export"))
            substitute(module("com.isycat.cardstudio:kit-model")).using(project(":kit-model"))
            substitute(module("com.isycat.cardstudio:kit-editor")).using(project(":kit-editor"))
            substitute(module("com.isycat.cardstudio:generator-api")).using(project(":generator-api"))
            substitute(module("com.isycat.cardstudio:kit-dev")).using(project(":kit-dev"))
            substitute(module("com.isycat.cardstudio:studio-shell")).using(project(":studio-shell"))
        }
    }
}

// Kotlin's browser build fetches Node.js, Yarn, Binaryen and the packages webpack needs the first time it runs: into the
// build's own folder (build/tools), not the machine's Gradle home or Yarn's own cache. Node.js and Binaryen are set up
// for each project that builds for the browser, Yarn once for the build.
gradle.rootProject {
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
}

// When another build includes this one, its outputs go to build/included-by/<including build's folder>-<path hash>/
// so builds that run at the same time never write the same files.
generateSequence(gradle) { it.parent }.last().takeIf { it !== gradle }?.startParameter?.let { start ->
    val root = (start.projectDir ?: start.currentDir).canonicalFile
    val folder = "build/included-by/${root.name}-${"%08x".format(root.path.hashCode())}"
    gradle.beforeProject { layout.buildDirectory.set(layout.projectDirectory.dir(folder)) }
}
