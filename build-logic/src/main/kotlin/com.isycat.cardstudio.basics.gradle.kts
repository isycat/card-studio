import com.isycat.cardstudio.gradle.BasicsTask
import com.isycat.cardstudio.gradle.BasicsSource
import com.isycat.cardstudio.gradle.CheckBasics
import com.isycat.cardstudio.gradle.PackBasics
import com.isycat.cardstudio.gradle.UnpackBasics
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

// For a card plugin's :model module: the fonts, symbols and card designs the plugin draws with are kept out of its
// repository, in a bundle the kit downloads once (the kit's Basics). The module's `<plugin>/basics.txt` names the bundle,
// and the module's code gets it as the constant BASICS.
//   gradlew unpackBasics  writes the bundle's files into the plugin's basics/ folder, which git ignores, to edit them
//   gradlew packBasics    makes a new bundle of that folder, and names it in basics.txt
// The new bundle goes up with card-studio-web's deployPacks. `check` fails when such a file is in the repository, but
// for the tests' own.

val pinFile = provider { fileTree("src/commonMain/resources") { include("*/basics.txt") }.singleFile }

tasks.withType<BasicsTask>().configureEach {
    group = "assets"
    pin.fileProvider(pinFile)
    store.fileProvider(
        providers.environmentVariable("CARDSTUDIO_BASICS").map(::File)
            .orElse(providers.systemProperty("user.home").map { File(it, ".cardstudio/basics") }),
    )
    unpacked.set(rootProject.file("basics"))
}
tasks.register<UnpackBasics>("unpackBasics") {
    description = "Writes the files of the plugin's bundle of fonts, symbols and card designs into basics/, to edit"
}
tasks.register<PackBasics>("packBasics") {
    description = "Makes a new bundle of the files in basics/, and names it in basics.txt"
}

val basicsSource by tasks.registering(BasicsSource::class) {
    description = "Writes the constant that names the plugin's bundle"
    pin.fileProvider(pinFile)
    // Known once the module's build script has run.
    packageName.set(provider { "${project.group}.model" })
    sources.set(layout.buildDirectory.dir("generated/basics"))
}
plugins.withId("org.jetbrains.kotlin.multiplatform") {
    the<KotlinMultiplatformExtension>().sourceSets.named("commonMain") { kotlin.srcDir(basicsSource) }
}

val checkBasics by tasks.registering(CheckBasics::class) {
    description = "Checks that no file of the plugin's bundle is in the repository"
    group = "verification"
    val folders = rootProject.subprojects.flatMap { module -> module.file("src").listFiles().orEmpty().filter { it.name.endsWith("Main") }.map { it.resolve("resources") } }
    plugin.set(rootProject.name)
    pin.fileProvider(pinFile)
    resources.from(folders)
    folders.forEach { files.from(fileTree(it)) }
    report.set(layout.buildDirectory.file("basics-check.txt"))
}
tasks.matching { it.name == "check" }.configureEach { dependsOn(checkBasics) }
