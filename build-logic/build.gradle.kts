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
