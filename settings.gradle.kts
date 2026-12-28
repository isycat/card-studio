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

// eufymake-lib writes eufyMake Studio projects (.empf), for the eufyMake export plugin. It's its own repository,
// a submodule consumed as a composite build, always at the commit this repository pins.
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
// What the card editors share: the icon markup card text is written in (no Compose), and the editor (its panels, the
// card's view, pictures, exports and undo), a module of the editor module host.
include(":kit-model")
include(":kit-editor")
// What the kit's and the card plugins' tests share.
include(":kit-testing")
// A card file as the pictures it's printed from, for the programs that print cards.
include(":card-files")
// Editor modules that a program loads as it runs, each a file of its own: what the two say to each other, the program's
// side and the module's.
include(":module-link")
include(":module-loader")
include(":module-entry")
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
