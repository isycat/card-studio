pluginManagement {
    repositories {
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
        google()
        gradlePluginPortal()
        mavenCentral()
        maven("https://jitpack.io")
    }
}

// The fallback list. Every project declares these itself as well (root build.gradle.kts, `allprojects`), because a
// plugin that adds a project repository makes Gradle ignore this list for that project — and under Gradle's default
// PREFER_PROJECT mode the project list is what actually resolves. Keep the two in step.
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
        maven("https://jogamp.org/deployment/maven")
        maven("https://jitpack.io")
        maven("https://repo.isycat.com") { content { includeGroupAndSubgroups("com.isycat") } }
    }
}

rootProject.name = "card-studio"

// compose-lib is a shared component library, consumed as a composite build so local
// changes are picked up immediately. The explicit substitution maps the published
// coordinate to the local project so new local components are visible without publishing.
includeBuild("compose-lib") {
    dependencySubstitution {
        substitute(module("com.isycat.compose:compose-lib")).using(project(":"))
    }
}

// eufymake-lib writes eufyMake Studio projects (.empf), for the eufyMake export plugin. It's its own repository,
// a submodule consumed as a composite build too, always at the commit this repository pins.
check(file("eufymake-lib/settings.gradle.kts").isFile) { "eufymake-lib isn't checked out: run `git submodule update --init`" }
includeBuild("eufymake-lib") {
    dependencySubstitution {
        substitute(module("com.github.isycat:eufymake-lib")).using(project(":"))
    }
}

// Layout maths, image loading and the per-layer PNG export, with no Compose dependency.
include(":core")
// Layered .psd and .afphoto files, for the plugins' exports (no Compose dependency either).
include(":layered-export")
// What the card editor plugins share, bundled into each plugin like layered-export: the icon markup card text is written
// in (no Compose), and the editor (panel controls, icon text fields, dialogs, undo).
include(":kit-model")
include(":kit-editor")
// The contract between a shell (this app, or the web app) and the card generators in its tabs, for every platform.
include(":generator-api")
// A stand-in for this app, for a card plugin's `run` and screenshot tests.
include(":kit-dev")
// The shell the desktop app and the web app share: the theme, the new tab and the title bar tabs' order.
include(":studio-shell")
include(":app")

// The plugin API that .csplugin jars build against, and the plugins shipped with the app.
include(":plugin-api")
include(":example-plugin")
include(":eufymake-export-plugin")

// When another build includes this one, its outputs go to build/included-by/<including build's folder>-<path hash>/
// so builds that run at the same time never write the same files.
generateSequence(gradle) { it.parent }.last().takeIf { it !== gradle }?.startParameter?.let { start ->
    val root = (start.projectDir ?: start.currentDir).canonicalFile
    val folder = "build/included-by/${root.name}-${"%08x".format(root.path.hashCode())}"
    gradle.beforeProject { layout.buildDirectory.set(layout.projectDirectory.dir(folder)) }
}
