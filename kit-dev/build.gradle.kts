// A stand-in for cardSTUDIO, for working on a card plugin without the app: its theme, its rail with the project menu
// (which shows the selected tab's own items, as the app does), its status bar, and the way it routes keys. A plugin's
// `gradlew :plugin:run` opens its editor in it, and its screenshot tests draw it there.
plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    kotlin("plugin.compose")
}

kotlin {
    jvmToolchain(21)
}

group = "com.isycat.cardstudio"

// The version the editor host brings (gradle/host.gradle.kts).
val composeLib: String by rootProject.extra

dependencies {
    api(project(":kit-editor"))
    api(project(":plugin-api"))
    // The app's theme, so a plugin's run and screenshots look as it does in the app. Only here: the kit itself and the
    // plugins don't depend on the shell, and this module isn't bundled into them.
    implementation(project(":studio-shell"))
    api("com.isycat.compose:compose-lib:$composeLib")
    api(compose.desktop.currentOs)
    api(compose.material3)
    api(compose.materialIconsExtended)
}
