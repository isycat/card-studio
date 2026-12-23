plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation("com.twelvemonkeys.imageio:imageio-webp:3.15.3")
    // Project files (.cshproj) are YAML, read and written through kotlinx.serialization.
    api("org.jetbrains.kotlinx:kotlinx-serialization-core:1.12.0")
    implementation("com.charleskorn.kaml:kaml:0.104.0")
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    // A full-res A4 sheet is ~500MB as ARGB, more than the default test heap.
    maxHeapSize = "2g"
}
