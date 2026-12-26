plugins {
    `kotlin-dsl`
}

// The Gradle plugins the card plugins build with. A plugin runs on cardSTUDIO's Kotlin and Compose, so it must be built
// with exactly the same versions, and it's linted with the same tools: keep these in step with the plugins block of
// cardSTUDIO's root build.gradle.kts. Applying the settings plugin puts them all on a card plugin's classpath, so its
// modules apply them without versions.
dependencies {
    implementation("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    implementation("org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.4.21")
    // Not applied here: the plugins' :model and :render apply it themselves.
    implementation("org.jetbrains.kotlin:kotlin-serialization:2.4.21")
    implementation("org.jetbrains.compose:compose-gradle-plugin:1.13.0")
    implementation("org.jlleitschuh.gradle:ktlint-gradle:14.2.0")
    implementation("io.gitlab.arturbosch.detekt:detekt-gradle-plugin:1.23.8")
    // For MergeJars, which copies the libraries' compressed entries into the .csplugin as they are, and PackBasics (tar).
    implementation("org.apache.commons:commons-compress:1.27.1")
}

// Published too, for a build without cardSTUDIO beside it (card-studio-web): `gradlew -p build-logic publish…`.
group = "com.isycat.cardstudio"
apply(from = "src/main/kotlin/com.isycat.cardstudio.publish.gradle.kts")

apply(from = "../gradle/host.gradle.kts")

// CARD_STUDIO and COMPOSE_LIB, for the card plugins and the web app: cardSTUDIO's modules are published with this build,
// as its version, and compose-lib's version is the one cardSTUDIO's editor host brings.
val composeLib: String by extra
val compose: String by extra
val editorHost: String by extra
val versions by tasks.registering {
    val name = version.toString()
    // Locals, so the configuration cache keeps the text rather than this script.
    val composeLib = composeLib
    val compose = compose
    val editorHost = editorHost
    val sources = layout.buildDirectory.dir("generated/versions")
    inputs.property("version", name)
    inputs.property("composeLib", composeLib)
    inputs.property("compose", compose)
    inputs.property("editorHost", editorHost)
    outputs.dir(sources)
    doLast {
        val file = sources.get().file("com/isycat/cardstudio/gradle/Versions.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            package com.isycat.cardstudio.gradle

            /** The version of cardSTUDIO's modules that a card plugin or the web app is published against. */
            const val CARD_STUDIO = "$name"

            /** The version of compose-lib that cardSTUDIO, its card plugins and the web app are built with. */
            const val COMPOSE_LIB = "$composeLib"

            /** The version of Compose (com.isycat.compose) the card plugins are built with. */
            const val COMPOSE = "$compose"

            /** The version of the editor module host the card plugins are built for. */
            const val EDITOR_HOST = "$editorHost"

            """.trimIndent(),
        )
    }
}

sourceSets.main { kotlin.srcDir(versions) }
