// The eufyMake export: writes the sheets as an eufyMake Studio project (.empf) to print on an E1, using eufymake-lib.
// Built as eufymake-export.csplugin and shipped in the plugins folder beside the exe.
plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    kotlin("plugin.compose")
}

kotlin {
    jvmToolchain(21)
}

// The version the editor host brings (gradle/host.gradle.kts).
val composeLib: String by rootProject.extra

dependencies {
    // cardSTUDIO provides all of these when it loads the plugin, so the plugin bundles only its own classes and
    // eufymake-lib's (see the jar below).
    compileOnly(project(":plugin-api"))
    compileOnly("com.isycat.compose:compose-lib:$composeLib")
    compileOnly(compose.desktop.currentOs)
    compileOnly(compose.material3)
    compileOnly(compose.materialIconsExtended)
    implementation("com.github.isycat:eufymake-lib:v1.0.0")

    testImplementation(kotlin("test"))
    testImplementation(project(":plugin-api"))
    testImplementation(compose.desktop.currentOs)
}

tasks.test {
    useJUnitPlatform()
    maxHeapSize = "2g"
}

tasks.jar {
    archiveBaseName.set("eufymake-export")
    archiveVersion.set("")
    archiveExtension.set("csplugin")
    // eufymake-lib goes inside the plugin. What it needs besides (Kotlin, kotlinx.serialization) cardSTUDIO already has.
    val runtime = configurations.runtimeClasspath
    dependsOn(runtime)
    from({ runtime.get().filter { it.name.startsWith("eufymake-lib") }.map(::zipTree) }) {
        exclude("META-INF/MANIFEST.MF", "META-INF/*.kotlin_module")
    }
}
