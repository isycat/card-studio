// The Gradle setup the card plugins (card-studio-ptcg-plugin, card-studio-mtg-plugin) share: their settings, their lint
// and their :plugin module, each a plugin here. A card plugin includes this build from its settings' pluginManagement.
// cardSTUDIO's own build doesn't use it.
pluginManagement {
    repositories {
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
        // The editor host's packages, read for compose-lib's version (../gradle/host.gradle.kts).
        maven("https://repo.isycat.com") { content { includeGroupAndSubgroups("com.isycat") } }
    }
}

rootProject.name = "build-logic"

// When another build includes this one, its outputs go to build/included-by/<including build's folder>-<path hash>/
// so builds that run at the same time never write the same files.
generateSequence(gradle) { it.parent }.last().takeIf { it !== gradle }?.startParameter?.let { start ->
    val root = (start.projectDir ?: start.currentDir).canonicalFile
    val folder = "build/included-by/${root.name}-${"%08x".format(root.path.hashCode())}"
    gradle.beforeProject { layout.buildDirectory.set(layout.projectDirectory.dir(folder)) }
}
