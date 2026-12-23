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
    implementation("org.jetbrains.compose:compose-gradle-plugin:1.12.2")
    implementation("org.jlleitschuh.gradle:ktlint-gradle:14.2.0")
    implementation("io.gitlab.arturbosch.detekt:detekt-gradle-plugin:1.23.8")
    // For MergeJars, which copies the libraries' compressed entries into the .csplugin as they are, and PackBasics (tar).
    implementation("org.apache.commons:commons-compress:1.27.1")
}

// Published too, for a build without cardSTUDIO beside it (card-studio-web): `gradlew -p build-logic publish…`.
group = "com.isycat.cardstudio"
apply(from = "src/main/kotlin/com.isycat.cardstudio.publish.gradle.kts")

// CARD_STUDIO, for the card plugins and the web app: cardSTUDIO's modules are published with this build, as its version.
val cardStudioVersion by tasks.registering {
    val name = version.toString()
    val sources = layout.buildDirectory.dir("generated/version")
    inputs.property("version", name)
    outputs.dir(sources)
    doLast {
        val file = sources.get().file("com/isycat/cardstudio/gradle/CardStudioVersion.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            package com.isycat.cardstudio.gradle

            /** The version of cardSTUDIO's modules that a card plugin or the web app is published against. */
            const val CARD_STUDIO = "$name"

            """.trimIndent(),
        )
    }
}

sourceSets.main { kotlin.srcDir(cardStudioVersion) }
