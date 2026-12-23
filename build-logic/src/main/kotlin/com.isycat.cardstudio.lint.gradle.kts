import com.isycat.cardstudio.gradle.isycatPackages
import io.gitlab.arturbosch.detekt.extensions.DetektExtension
import io.gitlab.arturbosch.detekt.getSupportedKotlinVersion
import org.jlleitschuh.gradle.ktlint.KtlintExtension

// For a card plugin's root project: every module's repositories, and the same lint as cardSTUDIO for each, ktlint for
// formatting (the plugin's .editorconfig) and detekt for code smells (its config/detekt/detekt.yml), both in `check`.

// Declared per project, not only in settings: a plugin that adds its own project repository makes Gradle ignore the
// settings list for that project. jogamp's repository is for compose-lib's webview: its jcef needs gluegen and jogl
// 2.5.0, which Maven Central doesn't have.
allprojects {
    repositories {
        google()
        mavenCentral()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
        maven("https://jogamp.org/deployment/maven")
        isycatPackages(providers)
    }
}

subprojects {
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
    apply(plugin = "io.gitlab.arturbosch.detekt")

    configure<KtlintExtension> {
        version.set("1.8.0")
        coloredOutput.set(false)
    }
    configure<DetektExtension> {
        buildUponDefaultConfig = true
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        parallel = true
        // A multiplatform module's code is in its source sets' folders, which detekt doesn't look in by itself.
        source.from(listOf("commonMain", "jvmMain", "wasmJsMain", "commonTest", "jvmTest").map { "src/$it/kotlin" })
    }
    // There are no browser tests (the plugins are tested on the desktop), so Compose's check of their setup has nothing
    // to check.
    tasks.matching { it.name == "checkComposeUiTestConfigurationForWasmJs" }.configureEach { enabled = false }
    // detekt 1.23 must run on the Kotlin compiler it was built with, not this build's Kotlin 2.4.
    configurations.matching { it.name == "detekt" }.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jetbrains.kotlin") useVersion(getSupportedKotlinVersion())
        }
    }
}
